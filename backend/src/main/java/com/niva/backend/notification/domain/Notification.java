package com.niva.backend.notification.domain;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

import com.niva.backend.notification.NotificationChannel;
import com.niva.backend.shared.i18n.Language;
import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.TenantId;
import org.hibernate.type.SqlTypes;

/** An outbox entry that turns into the delivery-log entry once it is finished. */
@Entity
@Table(name = "notifications")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Notification {

	@Id
	private UUID id;

	@TenantId
	@Column(name = "hospital_id", nullable = false, updatable = false)
	private UUID hospitalId;

	@Enumerated(EnumType.STRING)
	@JdbcTypeCode(SqlTypes.VARCHAR)
	@Column(nullable = false, updatable = false, length = 20)
	private NotificationChannel channel;

	@Enumerated(EnumType.STRING)
	@JdbcTypeCode(SqlTypes.VARCHAR)
	@Column(nullable = false, updatable = false, length = 40)
	private NotificationTemplate template;

	@Enumerated(EnumType.STRING)
	@JdbcTypeCode(SqlTypes.VARCHAR)
	@Column(nullable = false, updatable = false, length = 20)
	private Language language;

	@Convert(converter = EncryptedColumns.Recipient.class)
	@Column(nullable = false, updatable = false, length = 2000)
	private String recipient;

	/** The invite or appointment the message is about. */
	@Column(name = "reference_id", nullable = false, updatable = false)
	private UUID referenceId;

	/** The WhatsApp message this SMS replaces, because it could not be delivered. */
	@Column(name = "fallback_of", updatable = false)
	private UUID fallbackOf;

	@Convert(converter = EncryptedColumns.Variables.class)
	@JdbcTypeCode(SqlTypes.LONGVARCHAR)
	@Column
	private String variables;

	@Enumerated(EnumType.STRING)
	@JdbcTypeCode(SqlTypes.VARCHAR)
	@Column(nullable = false, length = 20)
	private NotificationStatus status;

	@Column(nullable = false)
	private int attempts;

	@Column(name = "next_attempt_at", nullable = false)
	private Instant nextAttemptAt;

	@Column(name = "sent_at")
	private Instant sentAt;

	@Column(name = "last_error", length = 200)
	private String lastError;

	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	@Column(name = "updated_at", nullable = false)
	private Instant updatedAt;

	@Version
	private Long version;

	public static Notification create(UUID hospitalId, NotificationChannel channel, NotificationTemplate template,
			Language language, String recipient, UUID referenceId, String variables, Instant now) {
		Notification notification = new Notification();
		notification.id = UUID.randomUUID();
		notification.hospitalId = hospitalId;
		notification.channel = channel;
		notification.template = template;
		notification.language = language;
		notification.recipient = recipient;
		notification.referenceId = referenceId;
		notification.variables = variables;
		notification.status = NotificationStatus.PENDING;
		notification.nextAttemptAt = now;
		notification.createdAt = now;
		notification.updatedAt = now;
		return notification;
	}

	/**
	 * The same message by SMS, because this WhatsApp message can't be delivered. Call before this one is finished,
	 * while its values are still there.
	 */
	public Notification bySms(String phone, Instant now) {
		if (this.channel != NotificationChannel.WHATSAPP) {
			throw new IllegalStateException("Only WhatsApp messages fall back to SMS");
		}
		Notification sms = create(this.hospitalId, NotificationChannel.SMS, this.template, this.language, phone,
				this.referenceId, this.variables, now);
		sms.fallbackOf = this.id;
		return sms;
	}

	/** Counts the attempt and hides the row from other dispatchers until the lease runs out. */
	public void claim(Instant leaseUntil) {
		this.attempts++;
		this.nextAttemptAt = leaseUntil;
	}

	public void markSent(Instant now) {
		markSent(now, false);
	}

	/** @param awaitingReport keep the values until the provider reports delivery, to send by SMS otherwise */
	public void markSent(Instant now, boolean awaitingReport) {
		this.status = NotificationStatus.SENT;
		this.sentAt = now;
		this.lastError = null;
		if (!awaitingReport) {
			this.variables = null;
		}
	}

	/** The provider reported that the message arrived. */
	public void delivered() {
		this.variables = null;
	}

	/** Whether the provider can still report it undelivered and it then goes by SMS. */
	public boolean isAwaitingReport() {
		return this.channel == NotificationChannel.WHATSAPP && this.status == NotificationStatus.SENT
				&& this.variables != null;
	}

	/** Accepted, but not delivered: the same message by SMS replaces it. */
	public void undelivered(String reason) {
		this.status = NotificationStatus.FAILED;
		this.lastError = reason;
		this.variables = null;
	}

	public void skip(String reason) {
		this.status = NotificationStatus.SKIPPED;
		this.lastError = reason;
		this.variables = null;
	}

	/** Trying again would not help. */
	public void giveUp(String reason) {
		this.status = NotificationStatus.FAILED;
		this.lastError = reason;
		this.variables = null;
	}

	/** Schedules the next attempt with exponential backoff, or gives up. */
	public void markFailed(String error, int maxAttempts, Duration retryDelay, Instant now) {
		this.lastError = error;
		if (this.attempts >= maxAttempts) {
			giveUp(error);
			return;
		}
		this.nextAttemptAt = now.plus(retryDelay.multipliedBy(1L << (this.attempts - 1)));
	}

	@PreUpdate
	void touch() {
		this.updatedAt = Instant.now();
	}

}
