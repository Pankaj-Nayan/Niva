package com.niva.backend.identity;

import java.util.UUID;

/**
 * An account asked for a new password and must get a link. Published inside the transaction. It
 * carries no token: the sender obtains one from {@link PasswordResetTokens} at delivery time.
 * @param hospitalId null for platform administrators
 */
public record PasswordResetRequested(UUID resetId, UUID hospitalId, String email, String displayName) {
}
