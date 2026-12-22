package com.niva.backend.receptionist.application;

import java.net.URI;
import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * @param serviceTokenTtl lifetime of tokens for and from AI services; one conversation turn must
 *     fit into it
 * @param toolCallsPerMinute limit per hospital
 * @param aiUrl base URL of the AI receptionist service
 * @param aiTimeout longest wait for an answer; the service itself gives up after 90 seconds
 * @param messagesPerMinute chat messages allowed per user
 * @param sessionIdle a conversation can't be continued after this long without a message; keep it
 *     below the AI service's session TTL
 */
@ConfigurationProperties("niva.receptionist")
public record ReceptionistProperties(
		@DefaultValue("3m") Duration serviceTokenTtl,
		@DefaultValue("120") int toolCallsPerMinute,
		@DefaultValue("http://localhost:8000") URI aiUrl,
		@DefaultValue("100s") Duration aiTimeout,
		@DefaultValue("20") int messagesPerMinute,
		@DefaultValue("30m") Duration sessionIdle) {
}
