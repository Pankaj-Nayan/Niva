package com.niva.backend.support;

import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

import com.niva.backend.notification.NotificationChannel;
import com.niva.backend.notification.NotificationSender;
import com.niva.backend.notification.OutboundMessage;

import org.springframework.boot.test.context.TestComponent;

/** Keeps messages in memory and can simulate a provider outage for one recipient. */
@TestComponent
public class RecordingNotificationSender implements NotificationSender {

	private final List<OutboundMessage> sent = new CopyOnWriteArrayList<>();

	private final Set<String> failing = ConcurrentHashMap.newKeySet();

	@Override
	public boolean supports(NotificationChannel channel) {
		return channel == NotificationChannel.EMAIL;
	}

	@Override
	public void send(OutboundMessage message) {
		if (this.failing.contains(message.recipient())) {
			throw new IllegalStateException("550 mailbox unavailable: " + message.recipient());
		}
		this.sent.add(message);
	}

	public List<OutboundMessage> sentTo(String recipient) {
		return this.sent.stream().filter(message -> message.recipient().equals(recipient)).toList();
	}

	public void failFor(String recipient, boolean fail) {
		if (fail) {
			this.failing.add(recipient);
		}
		else {
			this.failing.remove(recipient);
		}
	}

}
