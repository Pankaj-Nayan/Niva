package com.niva.backend.identity;

import java.util.Optional;
import java.util.UUID;

/**
 * Issues the secret part of an invite link at the moment it is delivered, so the raw token is
 * never stored: not with the invite and not in a message queue.
 */
public interface InviteTokens {

	/**
	 * Replaces the invite's token and returns the new raw value. Links sent earlier stop working.
	 * Must run in the scope of the invite's hospital.
	 * @return empty if the invite is no longer pending
	 */
	Optional<String> issue(UUID inviteId);

}
