package com.niva.backend.receptionist.domain;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.TenantId;
import org.hibernate.type.SqlTypes;

/** A message from WhatsApp or Telegram, kept until it is answered. */
@Entity
@Table(name = "messenger_inbox")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class InboxMessage {

	public enum Kind {

		TEXT,

		/** Telegram: the user shared their own number; the content is that number. */
		CONTACT

	}

	public enum Status {

		PENDING, DONE, FAILED

	}

	@Id
	private UUID id;

	@TenantId
	@Column(name = "hospital_id", nullable = false, updatable = false)
	private UUID hospitalId;

	@Column(name = "chat_id", nullable = false, updatable = false)
	private UUID chatId;

	@Column(name = "provider_message_id", nullable = false, updatable = false, length = 100)
	private String providerMessageId;

	@Enumerated(EnumType.STRING)
	@JdbcTypeCode(SqlTypes.VARCHAR)
	@Column(nullable = false, updatable = false, length = 20)
	private Kind kind;

	@Convert(converter = EncryptedColumns.InboxContent.class)
	@Column(columnDefinition = "text")
	private String content;

	@Enumerated(EnumType.STRING)
	@JdbcTypeCode(SqlTypes.VARCHAR)
	@Column(nullable = false, length = 20)
	private Status status;

	@Column(nullable = false)
	private int attempts;

	@Column(name = "next_attempt_at", nullable = false)
	private Instant nextAttemptAt;

	@Column(name = "received_at", nullable = false, updatable = false)
	private Instant receivedAt;

	@Column(name = "processed_at")
	private Instant processedAt;

	@Version
	private Long version;

	public static InboxMessage received(UUID chatId, String providerMessageId, Kind kind, String content,
			Instant now) {
		InboxMessage message = new InboxMessage();
		message.id = UUID.randomUUID();
		message.chatId = chatId;
		message.providerMessageId = providerMessageId;
		message.kind = kind;
		message.content = content;
		message.status = Status.PENDING;
		message.nextAttemptAt = now;
		message.receivedAt = now;
		return message;
	}

	/** Due again after the lease, should this instance die while answering. */
	public void claim(Instant leaseEnd) {
		this.attempts++;
		this.nextAttemptAt = leaseEnd;
	}

	public void retryAfter(Duration delay, Instant now) {
		this.nextAttemptAt = now.plus(delay);
	}

	public void done(Instant now) {
		finish(Status.DONE, now);
	}

	public void failed(Instant now) {
		finish(Status.FAILED, now);
	}

	private void finish(Status status, Instant now) {
		this.status = status;
		this.processedAt = now;
		this.content = null;
	}

	@Override
	public String toString() {
		return "InboxMessage[" + this.id + ", " + this.kind + ", " + this.status + "]";
	}

}
