-- Who agreed, before a conversation, that an AI handles it. Belongs to the conversation, which knows the
-- caller for as long as it is kept.
CREATE TABLE receptionist_consents (
    id             BINARY(16)  NOT NULL,
    hospital_id    BINARY(16)  NOT NULL,
    session_id     BINARY(16)  NOT NULL,
    notice_version VARCHAR(20) NOT NULL COMMENT 'of the text the caller agreed to',
    recorded_by    BINARY(16)  NULL COMMENT 'staff who asked the caller; null if a patient agreed on the website',
    agreed_at      DATETIME(6) NOT NULL,
    CONSTRAINT pk_receptionist_consents PRIMARY KEY (id),
    CONSTRAINT uk_receptionist_consents_session UNIQUE (hospital_id, session_id),
    CONSTRAINT fk_receptionist_consents_session FOREIGN KEY (hospital_id, session_id)
        REFERENCES receptionist_sessions (hospital_id, id),
    CONSTRAINT fk_receptionist_consents_user FOREIGN KEY (recorded_by) REFERENCES identity_users (id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;
