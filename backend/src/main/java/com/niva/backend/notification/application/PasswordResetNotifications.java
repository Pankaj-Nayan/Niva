package com.niva.backend.notification.application;

import java.util.Map;

import com.niva.backend.hospital.HospitalDirectory;
import com.niva.backend.identity.PasswordResetRequested;
import com.niva.backend.notification.NotificationChannel;
import com.niva.backend.notification.NotificationSender;
import com.niva.backend.notification.OutboundMessage;
import com.niva.backend.notification.application.TemplateRenderer.Rendered;
import com.niva.backend.notification.domain.NotificationTemplate;
import com.niva.backend.shared.i18n.Language;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Staff messages go through the outbox. The outbox belongs to hospitals and platform
 * administrators have none, so theirs are sent directly, without retries.
 */
@Component
class PasswordResetNotifications {

	private static final Logger log = LoggerFactory.getLogger(PasswordResetNotifications.class);

	private final NotificationOutbox outbox;

	private final HospitalDirectory hospitals;

	private final NotificationSender sender;

	private final TemplateRenderer renderer;

	private final SecretLinks links;

	PasswordResetNotifications(NotificationOutbox outbox, HospitalDirectory hospitals, NotificationSender sender,
			TemplateRenderer renderer, SecretLinks links) {
		this.outbox = outbox;
		this.hospitals = hospitals;
		this.sender = sender;
		this.renderer = renderer;
		this.links = links;
	}

	@EventListener(condition = "#event.hospitalId() != null")
	void queueForStaff(PasswordResetRequested event) {
		this.outbox.enqueue(event.hospitalId(), NotificationChannel.EMAIL, NotificationTemplate.PASSWORD_RESET,
				this.hospitals.find(event.hospitalId()).orElseThrow().language(), event.email(), event.resetId(), Map.of("name", event.displayName()));
	}

	@TransactionalEventListener(condition = "#event.hospitalId() == null")
	void sendToPlatformAdmin(PasswordResetRequested event) {
		try {
			this.links.create(NotificationTemplate.PASSWORD_RESET, event.resetId()).ifPresent(link -> {
				Rendered text = this.renderer.render(NotificationTemplate.PASSWORD_RESET, Language.ENGLISH,
						Map.of("name", event.displayName(), "link", link));
				this.sender.send(new OutboundMessage(event.resetId(), NotificationChannel.EMAIL, event.email(),
						text.subject(), text.body()));
			});
		}
		catch (RuntimeException ex) {
			log.warn("Password reset {} could not be sent: {}", event.resetId(), ex.getClass().getSimpleName());
		}
	}

}
