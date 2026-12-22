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
import com.niva.backend.shared.i18n.Language;
import com.niva.backend.shared.privacy.PersonalData;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.TenantId;
import org.hibernate.type.SqlTypes;

/** A conversation with the AI receptionist. */
@Entity
@Table(name = "receptionist_sessions")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ReceptionistSession {

	private static final int MAX_REASON_LENGTH = 200;

	@Id
	private UUID id;

	@TenantId
	@Column(name = "hospital_id", nullable = false, updatable = false)
	private UUID hospitalId;

	@Enumerated(EnumType.STRING)
	@JdbcTypeCode(SqlTypes.VARCHAR)
	@Column(nullable = false, updatable = false, length = 20)
	private SessionChannel channel;

	/** The user, for {@link SessionChannel#STAFF} only. */
	@Column(name = "started_by", updatable = false)
	private UUID startedBy;

	/** For {@link SessionChannel#PATIENT} only: E.164. Removed together with the transcript. */
	@PersonalData
	@Column(name = "verified_phone", length = 16)
	private String verifiedPhone;

	/** For patients who stay signed in. Their access ends when the device is signed out. */
	@Column(name = "device_id", updatable = false)
	private UUID deviceId;

	@Enumerated(EnumType.STRING)
	@JdbcTypeCode(SqlTypes.VARCHAR)
	@Column(nullable = false, updatable = false, length = 20)
	private Language language;

	@Enumerated(EnumType.STRING)
	@JdbcTypeCode(SqlTypes.VARCHAR)
	@Column(nullable = false, length = 20)
	private SessionStatus status;

	@Column(name = "last_intent", length = 20)
	private String lastIntent;

	@Convert(converter = EncryptedColumns.HandoffReason.class)
	@Column(name = "handoff_reason", length = 1200)
	private String handoffReason;

	@Column(name = "message_count", nullable = false)
	private int messageCount;

	@Column(name = "started_at", nullable = false, updatable = false)
	private Instant startedAt;

	@Column(name = "last_activity_at", nullable = false)
	private Instant lastActivityAt;

	@Column(name = "ended_at")
	private Instant endedAt;

	@Version
	private Long version;

	public static ReceptionistSession start(UUID startedBy, Language language, Instant now) {
		ReceptionistSession session = start(SessionChannel.STAFF, language, now);
		session.startedBy = startedBy;
		return session;
	}

	/** @param deviceId null if the patient doesn't stay signed in */
	public static ReceptionistSession startForPatient(String verifiedPhone, Language language, UUID deviceId,
			Instant now) {
		ReceptionistSession session = start(SessionChannel.PATIENT, language, now);
		session.verifiedPhone = verifiedPhone;
		session.deviceId = deviceId;
		return session;
	}

	private static ReceptionistSession start(SessionChannel channel, Language language, Instant now) {
		ReceptionistSession session = new ReceptionistSession();
		session.id = UUID.randomUUID();
		session.channel = channel;
		session.language = language;
		session.status = SessionStatus.ACTIVE;
		session.startedAt = now;
		session.lastActivityAt = now;
		return session;
	}

	public boolean isIdle(Duration limit, Instant now) {
		return this.lastActivityAt.plus(limit).isBefore(now);
	}

	/** Returns the position for a new message in the transcript. */
	public int nextPosition(Instant now) {
		this.lastActivityAt = now;
		return this.messageCount++;
	}

	public void detected(String intent) {
		this.lastIntent = intent;
	}

	public void handOff(String reason) {
		if (this.status == SessionStatus.ACTIVE) {
			this.status = SessionStatus.HANDOFF;
			this.handoffReason = (reason.length() > MAX_REASON_LENGTH) ? reason.substring(0, MAX_REASON_LENGTH)
					: reason;
		}
	}

	/** Ends the conversation, and with it the caller's access. */
	public void forgetCaller(Instant now) {
		end(now);
		this.verifiedPhone = null;
		this.handoffReason = null;
	}

	public void end(Instant now) {
		if (this.status != SessionStatus.ENDED) {
			this.status = SessionStatus.ENDED;
			this.endedAt = now;
		}
	}

}
