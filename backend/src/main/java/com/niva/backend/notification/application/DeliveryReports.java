package com.niva.backend.notification.application;

import java.time.Clock;
import java.time.Duration;
import java.util.Set;
import java.util.UUID;

import com.niva.backend.notification.domain.Notification;
import com.niva.backend.notification.domain.NotificationRepository;
import com.niva.backend.shared.tenancy.TenantContext;
import com.niva.backend.shared.tenancy.TenantContext.TenantScope;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * What Twilio reports about WhatsApp messages after accepting them. One that is not delivered goes by SMS, once.
 * Reports may come in any order and more than once.
 */
@Service
public class DeliveryReports {

	/** How long a sent WhatsApp message keeps its values, waiting for a report. */
	static final Duration WAIT = Duration.ofDays(1);

	private static final Logger log = LoggerFactory.getLogger(DeliveryReports.class);

	private static final Set<String> ARRIVED = Set.of("delivered", "read");

	private static final Set<String> LOST = Set.of("undelivered", "failed");

	private final NotificationRepository notifications;

	private final TransactionTemplate transactions;

	private final Clock clock;

	DeliveryReports(NotificationRepository notifications, TransactionTemplate transactions, Clock clock) {
		this.notifications = notifications;
		this.transactions = transactions;
		this.clock = clock;
	}

	/** Where Twilio reports on the message. */
	static String path(UUID notificationId) {
		return "/api/v1/webhooks/twilio/status/" + notificationId;
	}

	/**
	 * @param status Twilio's MessageStatus, such as delivered or undelivered
	 * @param errorCode Twilio's ErrorCode, or null
	 */
	public void report(UUID notificationId, String status, String errorCode) {
		boolean arrived = ARRIVED.contains(status);
		boolean lost = LOST.contains(status);
		if (!arrived && !lost) {
			return; // queued, sent: nothing to do yet
		}
		UUID hospitalId = TenantContext.callAs(TenantScope.platformWide(),
				() -> this.transactions.execute(tx -> this.notifications.findById(notificationId)
					.map(Notification::getHospitalId)
					.orElse(null)));
		if (hospitalId == null) {
			return; // deleted meanwhile, or not ours
		}
		TenantContext.runAs(TenantScope.hospital(hospitalId), () -> this.transactions.executeWithoutResult(tx -> {
			Notification message = this.notifications.findById(notificationId).orElseThrow();
			if (!message.isAwaitingReport()) {
				return; // reported before, or not a WhatsApp message
			}
			if (arrived) {
				message.delivered();
				return;
			}
			String code = (errorCode != null && errorCode.matches("\\d{1,6}")) ? errorCode : "none";
			log.warn("Notification {} was not delivered on WhatsApp (error {}), it goes by SMS", notificationId, code);
			this.notifications.save(message.bySms(message.getRecipient(), this.clock.instant()));
			message.undelivered("Not delivered on WhatsApp (error " + code + "); sent by SMS");
		}));
	}

}
