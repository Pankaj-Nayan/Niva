package com.niva.backend.audit;

import java.util.UUID;

/** @param patientId null if the record isn't linked to a registered patient */
public record AccessedRecord(Type type, UUID id, UUID patientId) {

	public static AccessedRecord patient(UUID id) {
		return new AccessedRecord(Type.PATIENT, id, id);
	}

	public static AccessedRecord appointment(UUID id, UUID patientId) {
		return new AccessedRecord(Type.APPOINTMENT, id, patientId);
	}

	/** A conversation with the AI receptionist. */
	public static AccessedRecord conversation(UUID id) {
		return new AccessedRecord(Type.CONVERSATION, id, null);
	}

	/** A volunteer blood donor of the hospital. */
	public static AccessedRecord donor(UUID id) {
		return new AccessedRecord(Type.DONOR, id, null);
	}

	public enum Type {

		PATIENT, APPOINTMENT, CONVERSATION, DONOR

	}

}
