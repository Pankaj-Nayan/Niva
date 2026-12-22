package com.niva.backend.receptionist.domain;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import com.niva.backend.shared.i18n.Language;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.TenantId;
import org.hibernate.type.SqlTypes;

/** How one hospital uses the AI receptionist. Stored once changed from the defaults. */
@Entity
@Table(name = "receptionist_settings")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ReceptionistSettings {

	public static final int DEFAULT_RETENTION_DAYS = 30;

	@Id
	private UUID id;

	@TenantId
	@Column(name = "hospital_id", nullable = false, updatable = false)
	private UUID hospitalId;

	@Column(nullable = false)
	private boolean enabled;

	/** Whether patients can chat on the hospital's website. Off until an administrator decides. */
	@Column(name = "widget_enabled", nullable = false)
	private boolean widgetEnabled;

	@Enumerated(EnumType.STRING)
	@JdbcTypeCode(SqlTypes.VARCHAR)
	@Column(nullable = false, length = 20)
	private Language language;

	/** Zero means transcripts are not stored at all. */
	@Column(name = "transcript_retention_days", nullable = false)
	private int transcriptRetentionDays;

	@Column(name = "updated_at", nullable = false)
	private Instant updatedAt;

	@Version
	private Long version;

	public static ReceptionistSettings defaults(Language language) {
		ReceptionistSettings settings = new ReceptionistSettings();
		settings.id = UUID.randomUUID();
		settings.enabled = true;
		settings.language = language;
		settings.transcriptRetentionDays = DEFAULT_RETENTION_DAYS;
		return settings;
	}

	public void update(boolean enabled, boolean widgetEnabled, Language language, int transcriptRetentionDays, Instant now) {
		this.enabled = enabled;
		this.widgetEnabled = widgetEnabled;
		this.language = language;
		this.transcriptRetentionDays = transcriptRetentionDays;
		this.updatedAt = now;
	}

}
