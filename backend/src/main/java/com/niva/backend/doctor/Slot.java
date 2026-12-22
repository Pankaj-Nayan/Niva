package com.niva.backend.doctor;

import java.time.Instant;

/** A half-open time range: {@code startAt} inclusive, {@code endAt} exclusive. */
public record Slot(Instant startAt, Instant endAt) {

	public boolean overlaps(Slot other) {
		return this.startAt.isBefore(other.endAt) && other.startAt.isBefore(this.endAt);
	}

}
