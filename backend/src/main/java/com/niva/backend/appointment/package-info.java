/**
 * Appointment management: booking, rescheduling, cancelling and tracking appointments between a
 * patient and a doctor. It is the authority for slot availability and double-booking prevention,
 * whether a booking comes from staff or from the AI receptionist.
 * <p>
 * It also numbers and calls the patients of a day.
 * <p>
 * Owns: {@code appointments}, {@code queue_tokens} (tenant-owned). Publishes appointment domain events consumed by
 * notifications.
 */
@ApplicationModule(displayName = "Appointment Management",
		allowedDependencies = { "shared", "audit", "hospital", "department", "doctor", "patient" })
package com.niva.backend.appointment;

import org.springframework.modulith.ApplicationModule;
