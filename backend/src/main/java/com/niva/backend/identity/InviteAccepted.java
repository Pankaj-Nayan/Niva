package com.niva.backend.identity;

import java.util.UUID;

/** A staff member accepted an invite and now has an account. Published inside the transaction. */
public record InviteAccepted(UUID userId, UUID hospitalId, String role, UUID departmentId, String displayName) {
}
