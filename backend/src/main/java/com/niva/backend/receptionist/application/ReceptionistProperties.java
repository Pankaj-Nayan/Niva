package com.niva.backend.receptionist.application;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * @param serviceTokenTtl lifetime of tokens for and from AI services; one conversation turn must
 *     fit into it
 * @param toolCallsPerMinute limit per hospital
 */
@ConfigurationProperties("niva.receptionist")
public record ReceptionistProperties(
		@DefaultValue("3m") Duration serviceTokenTtl,
		@DefaultValue("120") int toolCallsPerMinute) {
}
