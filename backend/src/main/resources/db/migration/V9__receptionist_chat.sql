CREATE TABLE receptionist_settings (
    id                        BINARY(16)  NOT NULL,
    hospital_id               BINARY(16)  NOT NULL,
    enabled                   BOOLEAN     NOT NULL,
    language                  VARCHAR(20) NOT NULL,
    transcript_retention_days INT         NOT NULL,
    updated_at                DATETIME(6) NOT NULL,
    version                   BIGINT      NOT NULL,
    CONSTRAINT pk_receptionist_settings PRIMARY KEY (id),
    CONSTRAINT uq_receptionist_settings_hospital UNIQUE (hospital_id),
    CONSTRAINT fk_receptionist_settings_hospital FOREIGN KEY (hospital_id) REFERENCES hospitals (id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

CREATE TABLE receptionist_sessions (
    id               BINARY(16)   NOT NULL,
    hospital_id      BINARY(16)   NOT NULL,
    started_by       BINARY(16)   NOT NULL,
    language         VARCHAR(20)  NOT NULL,
    status           VARCHAR(20)  NOT NULL,
    last_intent      VARCHAR(20)  NULL,
    handoff_reason   VARCHAR(200) NULL,
    message_count    INT          NOT NULL,
    started_at       DATETIME(6)  NOT NULL,
    last_activity_at DATETIME(6)  NOT NULL,
    ended_at         DATETIME(6)  NULL,
    version          BIGINT       NOT NULL,
    CONSTRAINT pk_receptionist_sessions PRIMARY KEY (id),
    CONSTRAINT uq_receptionist_sessions_tenant UNIQUE (hospital_id, id),
    CONSTRAINT fk_receptionist_sessions_hospital FOREIGN KEY (hospital_id) REFERENCES hospitals (id),
    CONSTRAINT fk_receptionist_sessions_user FOREIGN KEY (started_by) REFERENCES identity_users (id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

CREATE INDEX ix_receptionist_sessions_status ON receptionist_sessions (hospital_id, status, last_activity_at);

-- The transcript. Deleted after the hospital's retention period.
CREATE TABLE receptionist_messages (
    id          BINARY(16)  NOT NULL,
    hospital_id BINARY(16)  NOT NULL,
    session_id  BINARY(16)  NOT NULL,
    position    INT         NOT NULL,
    author      VARCHAR(20) NOT NULL,
    content     TEXT        NOT NULL,
    created_at  DATETIME(6) NOT NULL,
    CONSTRAINT pk_receptionist_messages PRIMARY KEY (id),
    CONSTRAINT uq_receptionist_messages_position UNIQUE (session_id, position),
    CONSTRAINT fk_receptionist_messages_session FOREIGN KEY (hospital_id, session_id)
        REFERENCES receptionist_sessions (hospital_id, id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

CREATE INDEX ix_receptionist_messages_created ON receptionist_messages (created_at);
