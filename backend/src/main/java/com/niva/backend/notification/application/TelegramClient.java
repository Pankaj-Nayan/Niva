package com.niva.backend.notification.application;

/**
 * Telegram's Bot API for one hospital's bot. The token is part of every address, so nothing a call throws may
 * carry the address or the cause.
 */
interface TelegramClient {

	/** @throws RejectedException if Telegram doesn't know the token */
	String username(String token);

	/** Telegram then posts every message to the bot to the address, with the secret in a header. */
	void setWebhook(String token, String url, String secret);

	/** @param contactButton label of a button that shares the user's own number, or null */
	void sendMessage(String token, String chatId, String text, String contactButton);

	/** Whether messages really leave, or only reach the simulator (development). */
	boolean isLive();

	class RejectedException extends RuntimeException {

		RejectedException() {
			super("Telegram rejected the bot token");
		}

	}

	class UnreachableException extends RuntimeException {

		UnreachableException() {
			super("Telegram could not be reached");
		}

	}

}
