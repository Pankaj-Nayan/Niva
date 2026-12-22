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

/** A question that a person has to answer by phone. */
@Entity
@Table(name = "receptionist_callbacks")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Callback {

	public static final int MAX_QUESTION_LENGTH = 500;

	@Id
	private UUID id;

	@TenantId
	@Column(name = "hospital_id", nullable = false, updatable = false)
	private UUID hospitalId;

	@Column(name = "session_id", nullable = false, updatable = false)
	private UUID sessionId;

	/** Null if staff ran the conversation. */
	@PersonalData
	@Column(updatable = false, length = 16)
	private String phone;

	@Enumerated(EnumType.STRING)
	@JdbcTypeCode(SqlTypes.VARCHAR)
	@Column(nullable = false, updatable = false, length = 20)
	private Language language;

	/** In the caller's words. */
	@PersonalData
	@Convert(converter = EncryptedColumns.Question.class)
	@Column(nullable = false, updatable = false, length = 3000)
	private String question;

	@Enumerated(EnumType.STRING)
	@JdbcTypeCode(SqlTypes.VARCHAR)
	@Column(nullable = false, length = 20)
	private CallbackStatus status;

	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	@Column(name = "closed_at")
	private Instant closedAt;

	@Column(name = "closed_by")
	private UUID closedBy;

	@Version
	private Long version;

	public static Callback open(ReceptionistSession session, String question, Instant now) {
		Callback callback = new Callback();
		callback.id = UUID.randomUUID();
		callback.sessionId = session.getId();
		callback.phone = session.getVerifiedPhone();
		callback.language = session.getLanguage();
		callback.question = question;
		callback.status = CallbackStatus.OPEN;
		callback.createdAt = now;
		return callback;
	}

	public void close(UUID userId, Instant now) {
		if (this.status == CallbackStatus.OPEN) {
			this.status = CallbackStatus.DONE;
			this.closedBy = userId;
			this.closedAt = now;
		}
	}

}
