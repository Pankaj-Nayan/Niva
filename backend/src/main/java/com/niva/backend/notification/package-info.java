/**
 * Notifications: delivers messages (appointment confirmations, reminders, cancellations) to
 * patients and staff. It reacts to domain events from other modules by writing to an outbox in the
 * same transaction. A scheduled dispatcher delivers from the outbox with retries.
 * <p>
 * It also carries conversations on WhatsApp and Telegram: it tells which hospital a message is for,
 * checks Twilio's signatures, takes Twilio's delivery reports (an undelivered WhatsApp message goes by
 * SMS) and sends replies from the hospital's number or bot. The receptionist module answers.
 * <p>
 * Owns: {@code notifications}, {@code messaging_channels} (a hospital's WhatsApp number and Telegram
 * bot, the bot's token encrypted) and {@code whatsapp_opt_ins} (hashes of numbers that opted in), all
 * tenant-owned. Twilio credentials come from the environment only.
 */
@ApplicationModule(displayName = "Notifications", 
		allowedDependencies = { "shared", "identity", "hospital", "doctor", "patient", "appointment" })
package com.niva.backend.notification;

import org.springframework.modulith.ApplicationModule;
