-- Conversations with patients on the hospital's website. They have no user account; the caller is
-- known by a phone number that was verified with a one-time code.
ALTER TABLE receptionist_settings
    ADD COLUMN widget_enabled BOOLEAN NOT NULL DEFAULT FALSE;

ALTER TABLE receptionist_sessions
    MODIFY COLUMN started_by BINARY(16) NULL,
    ADD COLUMN channel VARCHAR(20) NOT NULL DEFAULT 'STAFF',
    ADD COLUMN verified_phone VARCHAR(16) NULL,
    ADD CONSTRAINT ck_receptionist_sessions_caller CHECK (
        (channel = 'STAFF' AND started_by IS NOT NULL AND verified_phone IS NULL)
        OR (channel = 'PATIENT' AND started_by IS NULL));
