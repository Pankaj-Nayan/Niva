-- Languages of messages: a default per hospital, optionally another one per patient.
ALTER TABLE hospitals
    ADD COLUMN language VARCHAR(20) NOT NULL DEFAULT 'ENGLISH';

-- Hospitals that already chose a language for the AI receptionist most likely want the same here.
UPDATE hospitals h
    JOIN receptionist_settings s ON s.hospital_id = h.id
SET h.language = s.language;

ALTER TABLE patients
    ADD COLUMN language VARCHAR(20) NULL;

ALTER TABLE notifications
    ADD COLUMN language VARCHAR(20) NOT NULL DEFAULT 'ENGLISH';
