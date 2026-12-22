package com.niva.backend.notification.application;

import java.time.Clock;
import java.util.Map;
import java.util.UUID;

import com.niva.backend.notification.NotificationChannel;
import com.niva.backend.notification.domain.Notification;
import com.niva.backend.notification.domain.NotificationRepository;
import com.niva.backend.notification.domain.NotificationTemplate;
import com.niva.backend.shared.i18n.Language;
import tools.jackson.databind.json.JsonMapper;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Queues messages. Must join the caller's transaction: a message exists only if the change does. */
@Component
class NotificationOutbox {

	private final NotificationRepository notifications;

	private final JsonMapper jsonMapper;

	private final Clock clock;

	NotificationOutbox(NotificationRepository notifications, JsonMapper jsonMapper, Clock clock) {
		this.notifications = notifications;
		this.jsonMapper = jsonMapper;
		this.clock = clock;
	}

	@Transactional(propagation = Propagation.MANDATORY)
	public void enqueue(UUID hospitalId, NotificationChannel channel, NotificationTemplate template, Language language,
			String recipient, UUID referenceId, Map<String, String> variables) {
		this.notifications.save(Notification.create(hospitalId, channel, template, language, recipient, referenceId,
				this.jsonMapper.writeValueAsString(variables), this.clock.instant()));
	}

}
