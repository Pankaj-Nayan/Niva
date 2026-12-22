package com.niva.backend.doctor;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Tells slot computation which times are taken. Implemented by the appointment module, which
 * depends on this one, so the dependency is inverted.
 */
public interface BookedTimes {

	/** Booked ranges of the doctor that overlap {@code [from, to)}, within the current hospital. */
	List<Slot> between(UUID doctorId, Instant from, Instant to);

}
