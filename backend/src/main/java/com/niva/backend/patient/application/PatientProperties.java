package com.niva.backend.patient.application;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/** @param defaultCountryCode added to phone numbers given without one, e.g. {@code +91} */
@ConfigurationProperties("niva.patient")
/** @param familySize most family members reached through one number, against misuse */
public record PatientProperties(@DefaultValue("+91") String defaultCountryCode, @DefaultValue("8") int familySize) {
}
