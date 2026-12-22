-- Who viewed or changed patient data. Append-only, without names, phone numbers or other content.
CREATE TABLE access_log (
    id             BINARY(16)  NOT NULL COMMENT 'views: derived from who, what and the hour, so repeats are one row',
    hospital_id    BINARY(16)  NOT NULL,
    actor_type     VARCHAR(20) NOT NULL,
    actor_id       BINARY(16)  NULL COMMENT 'STAFF: account; PATIENT, AI_RECEPTIONIST: conversation; SYSTEM: null',
    action         VARCHAR(20) NOT NULL,
    record_type    VARCHAR(20) NOT NULL,
    record_id      BINARY(16)  NOT NULL,
    patient_id     BINARY(16)  NULL COMMENT 'no foreign key: the entry outlives the patient record',
    correlation_id VARCHAR(64) NULL,
    created_at     DATETIME(6) NOT NULL,
    CONSTRAINT pk_access_log PRIMARY KEY (id),
    CONSTRAINT fk_access_log_hospital FOREIGN KEY (hospital_id) REFERENCES hospitals (id),
    INDEX ix_access_log_time (hospital_id, created_at),
    INDEX ix_access_log_patient (hospital_id, patient_id, created_at),
    INDEX ix_access_log_actor (hospital_id, actor_id, created_at),
    INDEX ix_access_log_retention (created_at)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;
