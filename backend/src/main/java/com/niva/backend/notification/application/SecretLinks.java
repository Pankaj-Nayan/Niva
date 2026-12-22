package com.niva.backend.notification.application;

import java.util.Optional;
import java.util.UUID;

import com.niva.backend.identity.InviteTokens;
import com.niva.backend.identity.PasswordResetTokens;
import com.niva.backend.notification.domain.NotificationTemplate;

import org.springframework.stereotype.Component;

/**
 * Builds links with a one-time token. The token is created here, at delivery, so it never sits in
 * the outbox. It is in the fragment, so browsers never send it to a server or in a Referer.
 */
@Component
class SecretLinks {

	private final InviteTokens inviteTokens;

	private final PasswordResetTokens passwordResetTokens;

	private final NotificationProperties properties;

	SecretLinks(InviteTokens inviteTokens, PasswordResetTokens passwordResetTokens,
			NotificationProperties properties) {
		this.inviteTokens = inviteTokens;
		this.passwordResetTokens = passwordResetTokens;
		this.properties = properties;
	}

	static boolean isNeededBy(NotificationTemplate template) {
		return template == NotificationTemplate.STAFF_INVITE || template == NotificationTemplate.PASSWORD_RESET;
	}

	/** Empty if the invite or request the message is about is no longer valid. */
	Optional<String> create(NotificationTemplate template, UUID referenceId) {
		return switch (template) {
			case STAFF_INVITE -> this.inviteTokens.issue(referenceId).map(token -> link("/accept-invite", token));
			case PASSWORD_RESET ->
				this.passwordResetTokens.issue(referenceId).map(token -> link("/reset-password", token));
			default -> throw new IllegalArgumentException(template + " has no link");
		};
	}

	private String link(String page, String token) {
		return this.properties.frontendBaseUrl() + page + "#token=" + token;
	}

}
