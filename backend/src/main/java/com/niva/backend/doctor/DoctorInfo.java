package com.niva.backend.doctor;

import java.util.UUID;

/** @param userId the doctor's login account, or null */
public record DoctorInfo(UUID id, UUID departmentId, UUID userId, String fullName, String specialization,
		int consultationMinutes, boolean active) {
}
