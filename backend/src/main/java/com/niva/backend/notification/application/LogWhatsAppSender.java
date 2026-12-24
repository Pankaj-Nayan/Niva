package com.niva.backend.notification.application;

import java.util.Map;

import com.niva.backend.notification.Messenger;
import com.niva.backend.notification.WhatsAppSender;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/** Development sender: nothing leaves the machine. {@code prod} refuses to start with it. */
@Component
@ConditionalOnProperty(name = "niva.notification.whatsapp-sender", havingValue = "log")
class LogWhatsAppSender implements WhatsAppSender {

	private static final Logger log = LoggerFactory.getLogger(LogWhatsAppSender.class);

	private final boolean logContent;

	private final SimulatorInbox simulator;

	LogWhatsAppSender(NotificationProperties properties, SimulatorInbox simulator) {
		this.logContent = properties.logContent();
		this.simulator = simulator;
	}

	@Override
	public void send(String from, String to, String templateId, Map<String, String> values, String reportPath) {
		if (this.logContent) {
			log.info("[dev WhatsApp] from {} to {}: {} {}", from, to, templateId, values);
		}
		else {
			log.info("A WhatsApp message was not delivered: the log sender is active");
		}
	}

	@Override
	public void sendText(String from, String to, String text) {
		this.simulator.record(Messenger.WHATSAPP, to, text, false);
		if (this.logContent) {
			log.info("[dev WhatsApp] from {} to {}: {}", from, to, text);
		}
		else {
			log.info("A WhatsApp reply was not delivered: the log sender is active");
		}
	}

	@Override
	public SenderCheck check(String from) {
		return SenderCheck.NOT_LIVE;
	}

	@Override
	public boolean isLive() {
		return false;
	}

}
