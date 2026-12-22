package com.niva.backend.notification.application;

import java.time.Duration;

import com.niva.backend.notification.SmsSender;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/** Development sender: nothing leaves the machine. {@code prod} refuses to start with it. */
@Component
@ConditionalOnProperty(name = "niva.notification.sms-sender", havingValue = "log")
class LogSmsSender implements SmsSender {

	private static final Logger log = LoggerFactory.getLogger(LogSmsSender.class);

	private final boolean logContent;

	LogSmsSender(NotificationProperties properties) {
		this.logContent = properties.logContent();
	}

	@Override
	public void send(String phone, String text, Duration validFor) {
		if (this.logContent) {
			log.info("[dev SMS] to {}: {}", phone, text);
		}
		else {
			log.info("An SMS was not delivered: the log sender is active");
		}
	}

}
