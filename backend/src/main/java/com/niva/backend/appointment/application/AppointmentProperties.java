package com.niva.backend.appointment.application;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/** @param reminderLead how long before the appointment the reminder is sent */
@ConfigurationProperties("niva.appointment")
public record AppointmentProperties(@DefaultValue("24h") Duration reminderLead) {
}
