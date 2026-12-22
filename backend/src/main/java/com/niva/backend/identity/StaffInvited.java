package com.niva.backend.identity;

import java.util.UUID;

/**
 * An invite was created or resent and must be delivered. Published inside the transaction. It
 * carries no token: the sender obtains one from {@link InviteTokens} at delivery time.
 */
public record StaffInvited(UUID inviteId, UUID hospitalId, String email, String role) {
}
