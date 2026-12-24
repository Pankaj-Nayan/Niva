package com.niva.backend.notification.application;

import java.util.regex.Pattern;

import com.niva.backend.notification.Messenger;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/** Development: no bot is reached; replies go to the simulator. {@code prod} refuses to start with it. */
@Component
@ConditionalOnProperty(name = "niva.messaging.telegram-client", havingValue = "simulated")
class SimulatedTelegramClient implements TelegramClient {

	private static final Pattern TOKEN = Pattern.compile("(\\d+):[A-Za-z0-9_-]{30,}");

	private final SimulatorInbox simulator;

	SimulatedTelegramClient(SimulatorInbox simulator) {
		this.simulator = simulator;
	}

	@Override
	public String username(String token) {
		var matcher = TOKEN.matcher(token);
		if (!matcher.matches()) {
			throw new RejectedException();
		}
		return "simulated_" + matcher.group(1) + "_bot";
	}

	@Override
	public void setWebhook(String token, String url, String secret) {
	}

	@Override
	public void sendMessage(String token, String chatId, String text, String contactButton) {
		this.simulator.record(Messenger.TELEGRAM, chatId, text, contactButton != null);
	}

	@Override
	public boolean isLive() {
		return false;
	}

}
