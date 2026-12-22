package com.niva.backend.receptionist.domain;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.Immutable;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.TenantId;
import org.hibernate.type.SqlTypes;

/** One tool call of an AI service. Append-only. */
@Entity
@Immutable
@Table(name = "ai_audit_log")
@Getter
@Builder
@AllArgsConstructor(access = AccessLevel.PRIVATE)
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class AiAuditEntry {

	@Id
	private UUID id;

	@TenantId
	@Column(name = "hospital_id", nullable = false, updatable = false)
	private UUID hospitalId;

	@Column(nullable = false, length = 50)
	private String principal;

	@Column(name = "session_id")
	private UUID sessionId;

	@Column(nullable = false, length = 50)
	private String tool;

	/** JSON with names and phone numbers masked. */
	@JdbcTypeCode(SqlTypes.LONGVARCHAR)
	@Column(nullable = false)
	private String arguments;

	@Enumerated(EnumType.STRING)
	@JdbcTypeCode(SqlTypes.VARCHAR)
	@Column(nullable = false, length = 20)
	private ToolOutcome outcome;

	@Column(length = 500)
	private String result;

	@Column(name = "correlation_id", length = 64)
	private String correlationId;

	@Column(name = "duration_ms", nullable = false)
	private long durationMs;

	@Column(name = "created_at", nullable = false)
	private Instant createdAt;

}
