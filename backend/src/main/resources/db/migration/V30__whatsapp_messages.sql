-- WhatsApp messages to patients who opted in, sent through Twilio, with SMS when WhatsApp can't deliver.

-- A hospital's sender on a messaging channel, and the result of its last live check.
CREATE TABLE messaging_channels (
    id              BINARY(16)   NOT NULL,
    hospital_id     BINARY(16)   NOT NULL,
    channel         VARCHAR(20)  NOT NULL,
    address         VARCHAR(100) NOT NULL COMMENT 'WhatsApp: the sender number, E.164',
    enabled         BOOLEAN      NOT NULL,
    checked_at      DATETIME(6)  NULL,
    check_result    VARCHAR(30)  NULL,
    updated_at      DATETIME(6)  NOT NULL,
    updated_by      BINARY(16)   NOT NULL,
    version         BIGINT       NOT NULL,
    CONSTRAINT pk_messaging_channels PRIMARY KEY (id),
    CONSTRAINT uk_messaging_channels UNIQUE (hospital_id, channel),
    CONSTRAINT fk_messaging_channels_hospital FOREIGN KEY (hospital_id) REFERENCES hospitals (id),
    CONSTRAINT fk_messaging_channels_updated_by FOREIGN KEY (updated_by) REFERENCES identity_users (id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

-- Numbers whose holder agreed to get the hospital's messages on WhatsApp. Only a hash of the number is kept:
-- the number itself is already with the patient.
CREATE TABLE whatsapp_opt_ins (
    id              BINARY(16)  NOT NULL,
    hospital_id     BINARY(16)  NOT NULL,
    phone_hash      CHAR(64)    NOT NULL COMMENT 'SHA-256 of the number, E.164',
    opted_in_at     DATETIME(6) NOT NULL,
    opted_out_at    DATETIME(6) NULL,
    CONSTRAINT pk_whatsapp_opt_ins PRIMARY KEY (id),
    CONSTRAINT uk_whatsapp_opt_ins_phone UNIQUE (hospital_id, phone_hash),
    CONSTRAINT fk_whatsapp_opt_ins_hospital FOREIGN KEY (hospital_id) REFERENCES hospitals (id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

-- An SMS sent because the WhatsApp message it replaces could not be delivered.
ALTER TABLE notifications ADD COLUMN fallback_of BINARY(16) NULL AFTER reference_id;
