package com.niva.backend.notification.domain;

import java.util.Locale;

import com.niva.backend.shared.i18n.Language;

/** Each template is a text file per language: first line = subject, the rest = body. */
public enum NotificationTemplate {

	STAFF_INVITE, PASSWORD_RESET, APPOINTMENT_BOOKED, APPOINTMENT_RESCHEDULED, APPOINTMENT_CANCELLED, APPOINTMENT_REMINDER;

	public String resourcePath(Language language) {
		return "notification-templates/" + language.code() + "/" + name().toLowerCase(Locale.ROOT).replace('_', '-') + ".txt";
	}

}
