package com.niva.backend.notification.domain;

import java.time.Instant;
import java.util.UUID;

import com.niva.backend.notification.Messenger;
import com.niva.backend.notification.WhatsAppSender.SenderCheck;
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

/** A hospital's sender on a messaging channel, such as its WhatsApp number. One per channel. */
@Entity
@Table(name = "messaging_channels")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class MessagingChannel {

	@Id
	private UUID id;

	@TenantId
	@Column(name = "hospital_id", nullable = false, updatable = false)
	private UUID hospitalId;

	@Enumerated(EnumType.STRING)
	@JdbcTypeCode(SqlTypes.VARCHAR)
	@Column(nullable = false, updatable = false, length = 20)
	private Messenger channel;

	/** WhatsApp: the sender number, E.164; Telegram: the bot's username. Public, not personal data. */
	@Column(nullable = false, length = 100)
	private String address;

	/** Telegram: the bot's token. */
	@Convert(converter = EncryptedColumns.ChannelSecret.class)
	@Column(length = 1000)
	private String secret;

	/** Telegram: sent back with every update, so that only Telegram can post them. */
	@Convert(converter = EncryptedColumns.WebhookSecret.class)
	@Column(name = "webhook_secret", length = 500)
	private String webhookSecret;

	@Column(nullable = false)
	private boolean enabled;

	@Column(name = "checked_at")
	private Instant checkedAt;

	@Enumerated(EnumType.STRING)
	@JdbcTypeCode(SqlTypes.VARCHAR)
	@Column(name = "check_result", length = 30)
	private SenderCheck checkResult;

	@Column(name = "updated_at", nullable = false)
	private Instant updatedAt;

	@Column(name = "updated_by", nullable = false)
	private UUID updatedBy;

	@Version
	private Long version;

	public static MessagingChannel create(Messenger channel) {
		MessagingChannel created = new MessagingChannel();
		created.id = UUID.randomUUID();
		created.channel = channel;
		return created;
	}

	/** A new number has to be checked again. */
	public void configure(String address, boolean enabled, UUID by, Instant now) {
		if (!address.equals(this.address)) {
			this.checkedAt = null;
			this.checkResult = null;
		}
		this.address = address;
		this.enabled = enabled;
		this.updatedBy = by;
		this.updatedAt = now;
	}

	/** A new token gets a new webhook secret, and has to be checked again. */
	public void configureBot(String username, String token, String webhookSecret, boolean enabled, UUID by,
			Instant now) {
		if (!token.equals(this.secret)) {
			this.webhookSecret = webhookSecret;
		}
		this.secret = token;
		configure(username, enabled, by, now);
	}

	public void checked(SenderCheck result, Instant now) {
		this.checkResult = result;
		this.checkedAt = now;
	}

}
