/**
 * Appointment management: booking, rescheduling, cancelling and tracking appointments between a
 * patient and a doctor. It is the authority for slot availability and double-booking prevention,
 * whether a booking comes from staff or from the AI receptionist.
 * <p>
 * Owns: {@code appointments} (tenant-owned). Publishes appointment domain events consumed by
 * notifications.
 */
@ApplicationModule(displayName = "Appointment Management",
		allowedDependencies = { "shared", "hospital", "department", "doctor", "patient" })
package com.niva.backend.appointment;

import org.springframework.modulith.ApplicationModule;
