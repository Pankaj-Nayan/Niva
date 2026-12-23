-- Family members: patients without a phone of their own, reached through the number of a
-- family member who registered them with consent. One level only: the holder of the number
-- has no holder. Per hospital, like every patient.
ALTER TABLE patients DROP CHECK ck_patients_phone;

ALTER TABLE patients
    ADD COLUMN guardian_id BINARY(16) NULL COMMENT 'the patient whose phone number reaches this one',
    ADD COLUMN relationship VARCHAR(20) NULL COMMENT 'to the guardian, e.g. CHILD',
    ADD COLUMN family_consent_at DATETIME(6) NULL,
    ADD COLUMN family_consent_by BINARY(16) NULL COMMENT 'staff user; null: the verified caller',
    ADD CONSTRAINT fk_patients_guardian FOREIGN KEY (hospital_id, guardian_id) REFERENCES patients (hospital_id, id),
    ADD CONSTRAINT fk_patients_consent_by FOREIGN KEY (family_consent_by) REFERENCES identity_users (id),
    ADD CONSTRAINT ck_patients_phone CHECK (phone IS NOT NULL OR guardian_id IS NOT NULL OR anonymized_at IS NOT NULL),
    ADD CONSTRAINT ck_patients_family CHECK (guardian_id IS NULL OR (relationship IS NOT NULL AND family_consent_at IS NOT NULL));

CREATE INDEX ix_patients_guardian ON patients (hospital_id, guardian_id);
