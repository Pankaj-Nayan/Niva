package com.niva.backend.notification.application;

import com.niva.backend.notification.NotificationChannel;
import com.niva.backend.notification.NotificationSender;
import com.niva.backend.notification.OutboundMessage;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Component;

/** Sends plain-text e-mail. Connection settings: {@code spring.mail.*} ({@code NIVA_SMTP_*}). */
@Component
@ConditionalOnProperty(name = "niva.notification.sender", havingValue = "smtp")
class SmtpNotificationSender implements NotificationSender {

	private final JavaMailSender mailSender;

	private final String from;

	SmtpNotificationSender(JavaMailSender mailSender, NotificationProperties properties) {
		this.mailSender = mailSender;
		this.from = properties.from();
	}

	@Override
	public boolean supports(NotificationChannel channel) {
		return channel == NotificationChannel.EMAIL;
	}

	@Override
	public void send(OutboundMessage message) {
		SimpleMailMessage mail = new SimpleMailMessage();
		mail.setFrom(this.from);
		mail.setTo(message.recipient());
		mail.setSubject(message.subject());
		mail.setText(message.body());
		this.mailSender.send(mail);
	}

}
