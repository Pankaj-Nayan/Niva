package com.niva.backend.blood;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * @param revealsPerRequester donors' numbers one verified number may get in 24 hours
 * @param revealsPerDonor callers who may get one donor's number in 24 hours
 */
@ConfigurationProperties("niva.blood")
public record BloodProperties(@DefaultValue("5") int revealsPerRequester, @DefaultValue("3") int revealsPerDonor) {
}
