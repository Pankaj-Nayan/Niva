package com.niva.backend.notification.application;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * @param sender {@code log} (development) or {@code smtp}
 * @param from sender address of e-mails
 * @param frontendBaseUrl used to build links in messages
 * @param logContent let the log sender print whole messages. They contain personal data and
 *     working invite links, so enable it for local development only
 * @param retryDelay delay after the first failed attempt; doubles with every further one
 * @param retention how long finished entries are kept
 */
@ConfigurationProperties("niva.notification")
public record NotificationProperties(
		@DefaultValue("log") String sender,
		@DefaultValue("no-reply@niva.local") String from,
		@DefaultValue("http://localhost:3000") String frontendBaseUrl,
		boolean logContent,
		@DefaultValue("5") int maxAttempts,
		@DefaultValue("1m") Duration retryDelay,
		@DefaultValue("90d") Duration retention) {
}
