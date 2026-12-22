-- Questions the AI receptionist had no approved answer to. Staff call back and close them.
CREATE TABLE receptionist_callbacks (
    id          BINARY(16)   NOT NULL,
    hospital_id BINARY(16)   NOT NULL,
    session_id  BINARY(16)   NOT NULL,
    phone       VARCHAR(16)  NULL COMMENT 'verified number; null if staff ran the conversation',
    language    VARCHAR(20)  NOT NULL,
    question    VARCHAR(500) NOT NULL,
    status      VARCHAR(20)  NOT NULL,
    created_at  DATETIME(6)  NOT NULL,
    closed_at   DATETIME(6)  NULL,
    closed_by   BINARY(16)   NULL,
    version     BIGINT       NOT NULL,
    CONSTRAINT pk_receptionist_callbacks PRIMARY KEY (id),
    CONSTRAINT fk_receptionist_callbacks_session FOREIGN KEY (hospital_id, session_id)
        REFERENCES receptionist_sessions (hospital_id, id),
    CONSTRAINT fk_receptionist_callbacks_user FOREIGN KEY (closed_by) REFERENCES identity_users (id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

CREATE INDEX ix_receptionist_callbacks_status ON receptionist_callbacks (hospital_id, status, created_at);
