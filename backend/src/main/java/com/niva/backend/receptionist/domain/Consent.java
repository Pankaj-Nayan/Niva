package com.niva.backend.receptionist.domain;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.Immutable;
import org.hibernate.annotations.TenantId;

/** The caller of a conversation agreed that an AI handles it. */
@Entity
@Immutable
@Table(name = "receptionist_consents")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Consent {

	/**
	 * Of the text callers agree to, in {@code patient-chat-texts.ts}. Change both together, whenever the
	 * meaning of the text changes.
	 */
	public static final String CURRENT_NOTICE = "2026-12";

	@Id
	private UUID id;

	@TenantId
	@Column(name = "hospital_id", nullable = false, updatable = false)
	private UUID hospitalId;

	@Column(name = "session_id", nullable = false)
	private UUID sessionId;

	@Column(name = "notice_version", nullable = false, length = 20)
	private String noticeVersion;

	/** Staff who asked the caller. Null if a patient agreed on the website. */
	@Column(name = "recorded_by")
	private UUID recordedBy;

	@Column(name = "agreed_at", nullable = false)
	private Instant agreedAt;

	public static Consent of(ReceptionistSession session, Instant now) {
		Consent consent = new Consent();
		consent.id = UUID.randomUUID();
		consent.sessionId = session.getId();
		consent.noticeVersion = CURRENT_NOTICE;
		consent.recordedBy = session.getStartedBy();
		consent.agreedAt = now;
		return consent;
	}

}
