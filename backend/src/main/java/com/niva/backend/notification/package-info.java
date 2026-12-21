/**
 * Notifications: delivers messages (appointment confirmations, reminders, cancellations) to
 * patients and staff over channels such as SMS, e-mail or WhatsApp. It reacts to domain events
 * from other modules and keeps a delivery log with retries.
 * <p>
 * Owns: {@code notifications} (tenant-owned). Provider credentials come from the environment
 * only.
 */
@ApplicationModule(displayName = "Notifications", allowedDependencies = { "shared", "appointment", "patient" })
package com.niva.backend.notification;

import org.springframework.modulith.ApplicationModule;
