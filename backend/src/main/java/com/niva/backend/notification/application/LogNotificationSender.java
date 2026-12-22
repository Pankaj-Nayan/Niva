package com.niva.backend.notification.application;

import com.niva.backend.notification.NotificationChannel;
import com.niva.backend.notification.NotificationSender;
import com.niva.backend.notification.OutboundMessage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/** Development sender: nothing leaves the machine. */
@Component
@ConditionalOnProperty(name = "niva.notification.sender", havingValue = "log", matchIfMissing = true)
class LogNotificationSender implements NotificationSender {

	private static final Logger log = LoggerFactory.getLogger(LogNotificationSender.class);

	private final boolean logContent;

	LogNotificationSender(NotificationProperties properties) {
		this.logContent = properties.logContent();
	}

	@Override
	public boolean supports(NotificationChannel channel) {
		return true;
	}

	@Override
	public void send(OutboundMessage message) {
		if (this.logContent) {
			log.info("[dev {}] to {}\nSubject: {}\n\n{}", message.channel(), message.recipient(), message.subject(),
					message.body());
		}
		else {
			log.info("Notification {} not delivered: the log sender is active", message.notificationId());
		}
	}

}
