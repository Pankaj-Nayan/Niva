package com.niva.backend.receptionist.domain;

import java.time.Instant;
import java.util.UUID;

import com.niva.backend.shared.privacy.PersonalData;
import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Embedded;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.Immutable;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.TenantId;
import org.hibernate.type.SqlTypes;

/** One entry of a transcript. */
@Entity
@Immutable
@Table(name = "receptionist_messages")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ReceptionistMessage {

	@Id
	private UUID id;

	@TenantId
	@Column(name = "hospital_id", nullable = false, updatable = false)
	private UUID hospitalId;

	@Column(name = "session_id", nullable = false)
	private UUID sessionId;

	@Column(nullable = false)
	private int position;

	@Enumerated(EnumType.STRING)
	@JdbcTypeCode(SqlTypes.VARCHAR)
	@Column(nullable = false, length = 20)
	private MessageAuthor author;

	@PersonalData
	@Convert(converter = EncryptedColumns.Content.class)
	@JdbcTypeCode(SqlTypes.LONGVARCHAR)
	@Column(nullable = false)
	private String content;

	/** Null unless the answer came from a document. */
	@Embedded
	private MessageSource source;

	@Column(name = "created_at", nullable = false)
	private Instant createdAt;

	public static ReceptionistMessage of(ReceptionistSession session, MessageAuthor author, String content,
			MessageSource source, Instant now) {
		ReceptionistMessage message = new ReceptionistMessage();
		message.id = UUID.randomUUID();
		message.sessionId = session.getId();
		message.position = session.nextPosition(now);
		message.author = author;
		message.content = content;
		message.source = source;
		message.createdAt = now;
		return message;
	}

}
