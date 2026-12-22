-- An anonymized patient keeps the row, so that appointments still count in the hospital's history.
ALTER TABLE patients
    MODIFY COLUMN phone VARCHAR(16) NULL COMMENT 'E.164, e.g. +919876543210; null once anonymized',
    ADD COLUMN anonymized_at DATETIME(6) NULL,
    ADD CONSTRAINT ck_patients_phone CHECK (phone IS NOT NULL OR anonymized_at IS NOT NULL);
