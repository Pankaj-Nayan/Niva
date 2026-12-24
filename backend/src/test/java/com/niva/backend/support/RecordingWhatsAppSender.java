package com.niva.backend.support;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

import com.niva.backend.notification.WhatsAppSender;

import org.springframework.boot.test.context.TestComponent;

/**
 * Keeps the last WhatsApp message per number and can refuse a number or fail for it. Not live, so messages use
 * the names of the templates rather than approved ones.
 */
@TestComponent
public class RecordingWhatsAppSender implements WhatsAppSender {

	private final Map<String, Sent> sent = new ConcurrentHashMap<>();

	private volatile String refused;

	private volatile String failing;

	private volatile SenderCheck checkResult = SenderCheck.READY;

	private final Map<String, List<String>> texts = new ConcurrentHashMap<>();

	@Override
	public void send(String from, String to, String templateId, Map<String, String> values, String reportPath) {
		if (to.equals(this.refused)) {
			throw new NotReachableException();
		}
		if (to.equals(this.failing)) {
			throw new IllegalStateException("no route to " + to);
		}
		this.sent.put(to, new Sent(from, templateId, values));
	}

	@Override
	public void sendText(String from, String to, String text) {
		this.texts.computeIfAbsent(to, ignored -> new CopyOnWriteArrayList<>()).add(text);
	}

	/** Replies in conversations to the number, oldest first. */
	public List<String> textsTo(String phone) {
		return List.copyOf(this.texts.getOrDefault(phone, List.of()));
	}

	@Override
	public SenderCheck check(String from) {
		return this.checkResult;
	}

	@Override
	public boolean isLive() {
		return false;
	}

	/** The last message sent to the number, or null. */
	public Sent sentTo(String phone) {
		return this.sent.get(phone);
	}

	public void refuse(String phone) {
		this.refused = phone;
	}

	public void failFor(String phone) {
		this.failing = phone;
	}

	public void answerChecks(SenderCheck result) {
		this.checkResult = result;
	}

	public record Sent(String from, String templateId, Map<String, String> values) {
	}

}
