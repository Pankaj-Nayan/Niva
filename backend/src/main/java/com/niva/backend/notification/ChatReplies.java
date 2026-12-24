package com.niva.backend.notification;

/**
 * Replies in conversations that patients started on a messenger, from the current hospital's number or bot. Any
 * exception counts as not sent; its message holds no number, token or text.
 */
public interface ChatReplies {

	/** @param to E.164 */
	void whatsApp(String to, String text);

	/** @param contactButton the label of a button that shares the user's own number, or null for none */
	void telegram(String chatId, String text, String contactButton);

}
