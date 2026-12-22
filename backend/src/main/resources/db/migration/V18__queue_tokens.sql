-- Numbers for the patients of a doctor on one day. The status follows from called_at and the appointment.
CREATE TABLE queue_tokens (
    id             BINARY(16)  NOT NULL,
    hospital_id    BINARY(16)  NOT NULL,
    doctor_id      BINARY(16)  NOT NULL,
    appointment_id BINARY(16)  NOT NULL,
    queue_day      DATE        NOT NULL COMMENT 'in the hospital''s time zone',
    number         INT         NOT NULL,
    called_at      DATETIME(6) NULL,
    called_by      BINARY(16)  NULL,
    version        BIGINT      NOT NULL,
    CONSTRAINT pk_queue_tokens PRIMARY KEY (id),
    CONSTRAINT uk_queue_tokens_appointment UNIQUE (appointment_id),
    CONSTRAINT uk_queue_tokens_number UNIQUE (hospital_id, doctor_id, queue_day, number),
    CONSTRAINT fk_queue_tokens_appointment FOREIGN KEY (hospital_id, appointment_id)
        REFERENCES appointments (hospital_id, id),
    CONSTRAINT fk_queue_tokens_doctor FOREIGN KEY (hospital_id, doctor_id) REFERENCES doctors (hospital_id, id),
    CONSTRAINT fk_queue_tokens_user FOREIGN KEY (called_by) REFERENCES identity_users (id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;
