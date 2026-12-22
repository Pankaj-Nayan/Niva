package com.niva.backend.hospital;

import java.util.UUID;

/**
 * A platform admin created a hospital. Published inside the creating transaction, so a listener
 * that fails (for example because the admin email is taken) undoes the creation.
 */
public record HospitalOnboarded(UUID hospitalId, String adminEmail, UUID createdBy) {
}
