-- How urgent a conversation with the AI receptionist sounds, and who of the staff took it over.
ALTER TABLE receptionist_sessions
    ADD COLUMN urgency          VARCHAR(20)  NOT NULL DEFAULT 'NONE' COMMENT 'NONE, MEDIUM or HIGH; only rises',
    ADD COLUMN urgency_raised_at DATETIME(6) NULL,
    ADD COLUMN urgency_signs    VARCHAR(400) NULL COMMENT 'English names of warning signs, never the caller''s words',
    ADD COLUMN urgency_summary  TEXT         NULL COMMENT 'encrypted; for staff, has the caller''s words',
    ADD COLUMN taken_over_by    BINARY(16)   NULL COMMENT 'the member of staff who answers instead of the assistant',
    ADD COLUMN taken_over_at    DATETIME(6)  NULL,
    ADD CONSTRAINT fk_receptionist_sessions_taken_over_by FOREIGN KEY (taken_over_by) REFERENCES identity_users (id);

CREATE INDEX ix_receptionist_sessions_urgency ON receptionist_sessions (hospital_id, urgency, status);
