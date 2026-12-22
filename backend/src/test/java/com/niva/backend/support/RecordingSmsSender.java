package com.niva.backend.support;

import java.time.Duration;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.niva.backend.notification.SmsSender;

import org.springframework.boot.test.context.TestComponent;

/** Keeps the last text message per number and can simulate an outage for one. */
@TestComponent
public class RecordingSmsSender implements SmsSender {

	private static final Pattern CODE = Pattern.compile("\\b\\d{6}\\b");

	private final Map<String, String> sent = new ConcurrentHashMap<>();

	private volatile String failing;

	private volatile String refused;

	@Override
	public void send(String phone, String text, Duration validFor) {
		if (phone.equals(this.refused)) {
			throw new NumberRefusedException();
		}
		if (phone.equals(this.failing)) {
			throw new IllegalStateException("no route to " + phone);
		}
		this.sent.put(phone, text);
	}

	/** The last text sent to the number, or null. */
	public String sentTo(String phone) {
		return this.sent.get(phone);
	}

	public String codeSentTo(String phone) {
		Matcher matcher = CODE.matcher(this.sent.get(phone));
		if (!matcher.find()) {
			throw new AssertionError("No code was sent");
		}
		return matcher.group();
	}

	public void refuse(String phone) {
		this.refused = phone;
	}

	public void failFor(String phone) {
		this.failing = phone;
	}

}
