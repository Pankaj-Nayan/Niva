package com.niva.backend.knowledge.domain;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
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

@Entity
@Table(name = "knowledge_documents")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class KnowledgeDocument {

	/** Short enough for an AI model to read whole, so nothing has to be searched or cut. */
	public static final int MAX_LENGTH = 8_000;

	@Id
	private UUID id;

	@TenantId
	@Column(name = "hospital_id", nullable = false, updatable = false)
	private UUID hospitalId;

	/** Shown to patients as the source of an answer. */
	@Column(nullable = false, length = 150)
	private String title;

	@Enumerated(EnumType.STRING)
	@JdbcTypeCode(SqlTypes.VARCHAR)
	@Column(nullable = false, length = 20)
	private Topic topic;

	@JdbcTypeCode(SqlTypes.LONGVARCHAR)
	@Column(nullable = false)
	private String content;

	@Column(name = "updated_by", nullable = false)
	private UUID updatedBy;

	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	@Column(name = "updated_at", nullable = false)
	private Instant updatedAt;

	@Version
	private Long version;

	public static KnowledgeDocument create(Instant now) {
		KnowledgeDocument document = new KnowledgeDocument();
		document.id = UUID.randomUUID();
		document.createdAt = now;
		return document;
	}

	public void update(String title, Topic topic, String content, UUID updatedBy, Instant now) {
		this.title = title.strip();
		this.topic = topic;
		this.content = content.replace("\r\n", "\n").strip();
		this.updatedBy = updatedBy;
		this.updatedAt = now;
	}

}
