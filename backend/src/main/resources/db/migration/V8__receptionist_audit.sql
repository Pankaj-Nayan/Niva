-- Everything the AI receptionist did or tried to do. Arguments are stored with names and phone
-- numbers masked. There are no foreign keys to patients or appointments: the log is append-only.
CREATE TABLE ai_audit_log (
    id             BINARY(16)   NOT NULL,
    hospital_id    BINARY(16)   NOT NULL,
    principal      VARCHAR(50)  NOT NULL,
    session_id     BINARY(16)   NULL,
    tool           VARCHAR(50)  NOT NULL,
    arguments      TEXT         NOT NULL,
    outcome        VARCHAR(20)  NOT NULL,
    result         VARCHAR(500) NULL,
    correlation_id VARCHAR(64)  NULL,
    duration_ms    BIGINT       NOT NULL,
    created_at     DATETIME(6)  NOT NULL,
    CONSTRAINT pk_ai_audit_log PRIMARY KEY (id),
    CONSTRAINT fk_ai_audit_log_hospital FOREIGN KEY (hospital_id) REFERENCES hospitals (id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

CREATE INDEX ix_ai_audit_log_time ON ai_audit_log (hospital_id, created_at);
CREATE INDEX ix_ai_audit_log_session ON ai_audit_log (session_id);
