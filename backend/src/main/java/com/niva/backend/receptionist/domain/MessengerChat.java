package com.niva.backend.receptionist.domain;

import java.time.Instant;
import java.util.UUID;

import com.niva.backend.shared.i18n.Language;
import com.niva.backend.shared.privacy.PersonalData;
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

/** A WhatsApp number or Telegram chat that writes to the hospital, across its conversations. */
@Entity
@Table(name = "messenger_chats")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class MessengerChat {

	@Id
	private UUID id;

	@TenantId
	@Column(name = "hospital_id", nullable = false, updatable = false)
	private UUID hospitalId;

	@Enumerated(EnumType.STRING)
	@JdbcTypeCode(SqlTypes.VARCHAR)
	@Column(nullable = false, updatable = false, length = 20)
	private SessionMedium medium;

	@JdbcTypeCode(SqlTypes.CHAR)
	@Column(name = "chat_key", nullable = false, updatable = false, length = 64)
	private String chatKey;

	/** WhatsApp: the number, E.164; Telegram: the chat id. */
	@PersonalData
	@Convert(converter = EncryptedColumns.ChatAddress.class)
	@Column(nullable = false, updatable = false, length = 500)
	private String address;

	@PersonalData
	@Convert(converter = EncryptedColumns.ChatPhone.class)
	@Column(name = "verified_phone", length = 500)
	private String verifiedPhone;

	@JdbcTypeCode(SqlTypes.CHAR)
	@Column(name = "phone_hash", length = 64)
	private String phoneHash;

	@Enumerated(EnumType.STRING)
	@JdbcTypeCode(SqlTypes.VARCHAR)
	@Column(nullable = false, length = 20)
	private Language language;

	/** When the user agreed that an AI answers. Null: their messages don't reach it. */
	@Column(name = "consented_at")
	private Instant consentedAt;

	@Column(name = "session_id")
	private UUID sessionId;

	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	@Column(name = "last_message_at", nullable = false)
	private Instant lastMessageAt;

	@Version
	private Long version;

	/**
	 * @param verifiedPhone WhatsApp has verified the sender's number; null on Telegram
	 * @param phoneHash of the verified phone, or null
	 */
	public static MessengerChat open(SessionMedium medium, String chatKey, String address, String verifiedPhone,
			String phoneHash, Language language, Instant now) {
		MessengerChat chat = new MessengerChat();
		chat.id = UUID.randomUUID();
		chat.medium = medium;
		chat.chatKey = chatKey;
		chat.address = address;
		chat.verifiedPhone = verifiedPhone;
		chat.phoneHash = phoneHash;
		chat.language = language;
		chat.createdAt = now;
		chat.lastMessageAt = now;
		return chat;
	}

	public void received(Instant now) {
		this.lastMessageAt = now;
	}

	public void agreed(Instant now) {
		this.consentedAt = now;
	}

	public boolean hasAgreed() {
		return this.consentedAt != null;
	}

	/** Ends access by the old number with the conversation: the caller starts a new one. */
	public void verified(String phone, String phoneHash) {
		this.verifiedPhone = phone;
		this.phoneHash = phoneHash;
		this.sessionId = null;
	}

	public void speaks(Language language) {
		this.language = language;
		this.sessionId = null; // a conversation keeps its language
	}

	public void continues(UUID sessionId) {
		this.sessionId = sessionId;
	}

	/** The user wrote STOP: the next message asks for consent again. */
	public void stopped() {
		this.consentedAt = null;
		this.sessionId = null;
	}

	@Override
	public String toString() {
		return "MessengerChat[" + this.id + ", " + this.medium + "]";
	}

}
