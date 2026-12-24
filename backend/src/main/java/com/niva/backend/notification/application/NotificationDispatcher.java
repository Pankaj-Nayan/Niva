package com.niva.backend.notification.application;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;

import com.niva.backend.notification.NotificationChannel;
import com.niva.backend.notification.NotificationSender;
import com.niva.backend.notification.OutboundMessage;
import com.niva.backend.notification.SmsSender;
import com.niva.backend.notification.SmsSender.NumberRefusedException;
import com.niva.backend.notification.WhatsAppSender;
import com.niva.backend.notification.WhatsAppSender.NotReachableException;
import com.niva.backend.notification.application.TemplateRenderer.Rendered;
import com.niva.backend.notification.domain.Notification;
import com.niva.backend.notification.domain.NotificationRepository;
import com.niva.backend.shared.tenancy.TenantContext;
import com.niva.backend.shared.tenancy.TenantContext.TenantScope;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

import org.springframework.data.domain.Limit;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Delivers due outbox entries: claim in one short transaction, send outside any transaction,
 * record the outcome in another. If an instance dies in between, the entry becomes due again when
 * its lease ends, so delivery is at-least-once.
 */
@Component
public class NotificationDispatcher {

	private static final Logger log = LoggerFactory.getLogger(NotificationDispatcher.class);

	private static final int BATCH_SIZE = 20;

	/** Longer than a batch takes, even if every SMS runs into the provider's timeout. */
	private static final Duration LEASE = Duration.ofMinutes(5);

	/** News about an appointment is of little use much later. */
	private static final Duration SMS_VALIDITY = Duration.ofHours(10);

	private final NotificationRepository notifications;

	private final NotificationSender sender;

	private final Optional<SmsSender> smsSender;

	private final TemplateRenderer renderer;

	private final SecretLinks links;

	private final NotificationProperties properties;

	private final JsonMapper jsonMapper;

	private final TransactionTemplate transactions;

	private final Clock clock;

	private final Optional<WhatsAppSender> whatsAppSender;

	private final WhatsAppMessaging whatsApp;

	private final WhatsAppProperties whatsAppProperties;

	private final MessagingProperties messaging;

	NotificationDispatcher(NotificationRepository notifications, NotificationSender sender,
			Optional<SmsSender> smsSender, TemplateRenderer renderer,
			SecretLinks links, NotificationProperties properties, JsonMapper jsonMapper,
			TransactionTemplate transactions, Clock clock, Optional<WhatsAppSender> whatsAppSender,
			WhatsAppMessaging whatsApp, WhatsAppProperties whatsAppProperties, MessagingProperties messaging) {
		this.messaging = messaging;
		this.whatsAppSender = whatsAppSender;
		this.whatsApp = whatsApp;
		this.whatsAppProperties = whatsAppProperties;
		this.notifications = notifications;
		this.sender = sender;
		this.smsSender = smsSender;
		this.renderer = renderer;
		this.links = links;
		this.properties = properties;
		this.jsonMapper = jsonMapper;
		this.transactions = transactions;
		this.clock = clock;
	}

	@Scheduled(fixedDelayString = "${niva.notification.poll-interval:5s}")
	public void dispatchDue() {
		List<Notification> batch;
		do {
			batch = claimBatch();
			batch.forEach(claimed -> TenantContext.runAs(TenantScope.hospital(claimed.getHospitalId()),
					() -> deliver(claimed)));
		}
		while (batch.size() == BATCH_SIZE);
	}

	@Scheduled(cron = "${niva.notification.cleanup-cron:0 45 3 * * *}", zone = "UTC")
	public void purgeFinished() {
		Instant cutoff = this.clock.instant().minus(this.properties.retention());
		TenantContext.runAs(TenantScope.platformWide(), () -> this.transactions.executeWithoutResult(status -> {
			this.notifications.deleteFinishedBefore(cutoff);
			// No report came: the values are not needed any more.
			this.notifications.forgetValuesOfSentBefore(this.clock.instant().minus(DeliveryReports.WAIT));
		}));
	}

	private List<Notification> claimBatch() {
		return TenantContext.callAs(TenantScope.platformWide(), () -> this.transactions.execute(status -> {
			Instant now = this.clock.instant();
			List<Notification> due = this.notifications.findDueForUpdate(now, Limit.of(BATCH_SIZE));
			due.forEach(notification -> notification.claim(now.plus(LEASE)));
			return due;
		}));
	}

	private void deliver(Notification claimed) {
		if (claimed.getChannel() == NotificationChannel.WHATSAPP) {
			deliverOnWhatsApp(claimed);
			return;
		}
		if (claimed.getChannel() == NotificationChannel.SMS && this.smsSender.isEmpty()) {
			finish(claimed.getId(), notification -> notification.skip("No provider for " + claimed.getChannel()));
			return;
		}
		try {
			Map<String, String> variables = new HashMap<>(
					this.jsonMapper.readValue(claimed.getVariables(), new TypeReference<Map<String, String>>() {
					}));
			if (SecretLinks.isNeededBy(claimed.getTemplate())) {
				String link = this.links.create(claimed.getTemplate(), claimed.getReferenceId()).orElse(null);
				if (link == null) {
					finish(claimed.getId(), notification -> notification.skip("The link is no longer valid"));
					return;
				}
				variables.put("link", link);
			}
			Rendered text = this.renderer.render(claimed.getTemplate(), claimed.getLanguage(), variables);
			if (claimed.getChannel() == NotificationChannel.SMS) {
				this.smsSender.orElseThrow().send(claimed.getRecipient(), text.body().strip(), SMS_VALIDITY);
			}
			else {
				this.sender.send(new OutboundMessage(claimed.getId(), claimed.getChannel(), claimed.getRecipient(),
						text.subject(), text.body()));
			}
		}
		catch (NumberRefusedException ex) {
			log.warn("Notification {} can't be delivered: the number was refused", claimed.getId());
			finish(claimed.getId(), notification -> notification.giveUp("The provider refused the number"));
			return;
		}
		catch (RuntimeException ex) {
			// Provider messages can quote the recipient, so only the exception type is kept.
			String error = ex.getClass().getSimpleName();
			log.warn("Notification {} attempt {} failed: {}", claimed.getId(), claimed.getAttempts(), error);
			finish(claimed.getId(), notification -> notification.markFailed(error, this.properties.maxAttempts(),
					this.properties.retryDelay(), this.clock.instant()));
			return;
		}
		finish(claimed.getId(), notification -> notification.markSent(this.clock.instant()));
	}

	/** On WhatsApp if it can be, otherwise the same message goes by SMS. */
	private void deliverOnWhatsApp(Notification claimed) {
		Optional<String> from = this.whatsApp.activeSender();
		if (from.isEmpty()) {
			bySms(claimed.getId(), false, "WhatsApp is off for the hospital");
			return;
		}
		boolean live = this.whatsAppSender.map(WhatsAppSender::isLive).orElse(false);
		Optional<String> template = live
				? this.whatsAppProperties.templateId(claimed.getTemplate(), claimed.getLanguage())
				: Optional.of(claimed.getTemplate().name());
		if (template.isEmpty()) {
			bySms(claimed.getId(), false, "No approved WhatsApp template");
			return;
		}
		try {
			Map<String, String> variables = this.jsonMapper.readValue(claimed.getVariables(),
					new TypeReference<Map<String, String>>() {
					});
			// The order of the placeholders in the approved templates, see ADR-0028.
			Map<String, String> values = Map.of("1", variables.getOrDefault("patient", ""), "2",
					variables.getOrDefault("doctor", ""), "3", variables.getOrDefault("when", ""), "4",
					variables.getOrDefault("hospital", ""));
			this.whatsAppSender.orElseThrow()
				.send(from.get(), claimed.getRecipient(), template.get(), values, DeliveryReports.path(claimed.getId()));
		}
		catch (NotReachableException ex) {
			log.warn("Notification {} can't be delivered on WhatsApp, it goes by SMS", claimed.getId());
			bySms(claimed.getId(), true, "Not reachable on WhatsApp");
			return;
		}
		catch (RuntimeException ex) {
			String error = ex.getClass().getSimpleName();
			log.warn("Notification {} attempt {} on WhatsApp failed: {}", claimed.getId(), claimed.getAttempts(), error);
			if (claimed.getAttempts() >= this.whatsAppProperties.maxAttempts()) {
				bySms(claimed.getId(), true, error);
			}
			else {
				finish(claimed.getId(), notification -> notification.markFailed(error,
						this.whatsAppProperties.maxAttempts(), this.properties.retryDelay(), this.clock.instant()));
			}
			return;
		}
		// With delivery reports, the values stay until WhatsApp delivered: an undelivered message still goes by SMS.
		// Without a report they go a day later (purgeFinished).
		boolean reported = this.messaging.receivesWebhooks();
		finish(claimed.getId(), notification -> notification.markSent(this.clock.instant(), reported));
	}

	/**
	 * Queues the same message as an SMS and finishes the WhatsApp one, in one transaction.
	 * @param failed WhatsApp was tried and failed, rather than not tried at all
	 */
	void bySms(UUID id, boolean failed, String reason) {
		this.transactions.executeWithoutResult(status -> this.notifications.findById(id).ifPresent(whatsApp -> {
			this.notifications.save(whatsApp.bySms(whatsApp.getRecipient(), this.clock.instant()));
			if (failed) {
				whatsApp.giveUp(reason + "; sent by SMS");
			}
			else {
				whatsApp.skip(reason + "; sent by SMS");
			}
		}));
	}

	private void finish(UUID id, Consumer<Notification> outcome) {
		this.transactions
			.executeWithoutResult(status -> this.notifications.findById(id).ifPresent(outcome));
	}

}
