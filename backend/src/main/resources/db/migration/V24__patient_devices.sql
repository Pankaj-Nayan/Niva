-- Phones on which patients stay signed in. Deleting a row signs the device out at once.
CREATE TABLE patient_devices (
    id                   BINARY(16)  NOT NULL,
    hospital_id          BINARY(16)  NOT NULL,
    phone                VARCHAR(16) NOT NULL COMMENT 'E.164, verified with a code on this device',
    name                 VARCHAR(60) NOT NULL COMMENT 'kind of device and browser',
    token_hash           CHAR(64)    NOT NULL,
    previous_token_hash  CHAR(64)    NULL COMMENT 'accepted until the new one is used: the answer with it may have got lost',
    session_id           BINARY(16)  NULL COMMENT 'the latest conversation on this device',
    created_at           DATETIME(6) NOT NULL,
    last_used_at         DATETIME(6) NOT NULL,
    expires_at           DATETIME(6) NOT NULL,
    version              BIGINT      NOT NULL,
    CONSTRAINT pk_patient_devices PRIMARY KEY (id),
    CONSTRAINT fk_patient_devices_hospital FOREIGN KEY (hospital_id) REFERENCES hospitals (id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

CREATE INDEX ix_patient_devices_phone ON patient_devices (hospital_id, phone);
CREATE INDEX ix_patient_devices_expiry ON patient_devices (expires_at);

-- No foreign key: a conversation whose device is gone must keep its id, because that is what refuses access.
ALTER TABLE receptionist_sessions
    ADD COLUMN device_id BINARY(16) NULL COMMENT 'patients who stay signed in: access ends when the device is gone';
