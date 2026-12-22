package com.niva.backend.appointment;

import java.time.Instant;
import java.util.UUID;

/**
 * A patient's place in a doctor's queue today.
 * @param number what patients and staff call it by; it never changes during the day
 * @param ahead waiting patients with an earlier appointment, 0 unless this one is waiting
 */
public record QueueTicket(UUID appointmentId, UUID doctorId, int number, QueueStatus status, int ahead,
		Instant calledAt) {
}
