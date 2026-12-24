package com.niva.backend.notification;

import java.time.Instant;
import java.util.List;

/**
 * Replies that went to a simulated WhatsApp number or Telegram chat of the current hospital, while nothing is really
 * sent (development). Empty unless the simulator is on.
 */
public interface SimulatedReplies {

	/** Whether the simulator is on: development only. */
	boolean isOn();

	/** Oldest first, the latest 50. */
	List<Reply> to(Messenger messenger, String address);

	record Reply(String text, boolean asksForContact, Instant at) {

		@Override
		public String toString() {
			return "Reply[***]";
		}

	}

}
