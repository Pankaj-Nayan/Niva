package com.niva.backend.identity;

import java.util.Optional;
import java.util.UUID;

/** Issues the secret part of a password-reset link when it is delivered, like {@link InviteTokens}. */
public interface PasswordResetTokens {

	/**
	 * Replaces the request's token and returns the new raw value.
	 * @return empty if the request has expired or was used
	 */
	Optional<String> issue(UUID resetId);

}
