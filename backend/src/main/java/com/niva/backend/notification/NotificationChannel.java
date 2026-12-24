package com.niva.backend.notification;

public enum NotificationChannel {

	EMAIL, SMS,

	/** Only to numbers that opted in; SMS when WhatsApp can't deliver. */
	WHATSAPP

}
