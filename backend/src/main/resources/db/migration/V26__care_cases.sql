-- Urgent conversations become cases for the staff. Only staff move a case on or close it.
CREATE TABLE care_cases (
    id            BINARY(16)  NOT NULL,
    hospital_id   BINARY(16)  NOT NULL,
    session_id    BINARY(16)  NOT NULL COMMENT 'the conversation with the AI receptionist',
    urgency       VARCHAR(20) NOT NULL COMMENT 'MEDIUM or HIGH; only rises',
    state         VARCHAR(20) NOT NULL COMMENT 'OPEN, ESCALATED, TAKEN or RESOLVED',
    opened_at     DATETIME(6) NOT NULL,
    due_at        DATETIME(6) NOT NULL COMMENT 'escalated if nobody has taken it by then',
    assigned_to   BINARY(16)  NULL,
    assigned_at   DATETIME(6) NULL,
    resolved_by   BINARY(16)  NULL,
    resolved_at   DATETIME(6) NULL,
    outcome       VARCHAR(30) NULL,
    outcome_note  VARCHAR(3000) NULL COMMENT 'encrypted; can be health data',
    -- At most one open case per conversation.
    open_session  BINARY(16) GENERATED ALWAYS AS (IF(state = 'RESOLVED', NULL, session_id)) STORED,
    version       BIGINT      NOT NULL,
    CONSTRAINT pk_care_cases PRIMARY KEY (id),
    CONSTRAINT uq_care_cases_tenant UNIQUE (hospital_id, id),
    CONSTRAINT uq_care_cases_open_session UNIQUE (open_session),
    CONSTRAINT fk_care_cases_hospital FOREIGN KEY (hospital_id) REFERENCES hospitals (id),
    CONSTRAINT fk_care_cases_session FOREIGN KEY (hospital_id, session_id) REFERENCES receptionist_sessions (hospital_id, id),
    CONSTRAINT fk_care_cases_assigned FOREIGN KEY (assigned_to) REFERENCES identity_users (id),
    CONSTRAINT fk_care_cases_resolved FOREIGN KEY (resolved_by) REFERENCES identity_users (id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

CREATE INDEX ix_care_cases_state ON care_cases (hospital_id, state, due_at);
CREATE INDEX ix_care_cases_resolved ON care_cases (hospital_id, resolved_at);

-- What happened to a case, and who did it. Never changed.
CREATE TABLE care_case_events (
    id          BINARY(16)  NOT NULL,
    hospital_id BINARY(16)  NOT NULL,
    case_id     BINARY(16)  NOT NULL,
    type        VARCHAR(20) NOT NULL COMMENT 'OPENED, RAISED, ESCALATED, TAKEN, HANDED_OVER, RESOLVED',
    actor_id    BINARY(16)  NULL COMMENT 'null: the system',
    to_user     BINARY(16)  NULL COMMENT 'HANDED_OVER only',
    urgency     VARCHAR(20) NULL,
    at          DATETIME(6) NOT NULL,
    CONSTRAINT pk_care_case_events PRIMARY KEY (id),
    CONSTRAINT fk_care_case_events_case FOREIGN KEY (hospital_id, case_id) REFERENCES care_cases (hospital_id, id),
    CONSTRAINT fk_care_case_events_actor FOREIGN KEY (actor_id) REFERENCES identity_users (id),
    CONSTRAINT fk_care_case_events_to FOREIGN KEY (to_user) REFERENCES identity_users (id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

CREATE INDEX ix_care_case_events_case ON care_case_events (case_id, at);

-- Who is on duty for urgent cases now.
CREATE TABLE care_duty (
    id          BINARY(16)  NOT NULL,
    hospital_id BINARY(16)  NOT NULL,
    user_id     BINARY(16)  NOT NULL,
    since       DATETIME(6) NOT NULL,
    CONSTRAINT pk_care_duty PRIMARY KEY (id),
    CONSTRAINT uq_care_duty_user UNIQUE (hospital_id, user_id),
    CONSTRAINT fk_care_duty_hospital FOREIGN KEY (hospital_id) REFERENCES hospitals (id),
    CONSTRAINT fk_care_duty_user FOREIGN KEY (user_id) REFERENCES identity_users (id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;
