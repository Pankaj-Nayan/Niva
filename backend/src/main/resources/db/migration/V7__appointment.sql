-- Appointments. Double booking is prevented by a lock on the doctor plus an overlap check in the
-- service; uk_appointments_slot is the safety net in the database. active_start is null for
-- cancelled appointments, and null values never collide, so a cancelled slot can be booked again.
CREATE TABLE appointments (
    id              BINARY(16)   NOT NULL,
    hospital_id     BINARY(16)   NOT NULL,
    patient_id      BINARY(16)   NOT NULL,
    doctor_id       BINARY(16)   NOT NULL,
    department_id   BINARY(16)   NOT NULL,
    start_at        DATETIME(6)  NOT NULL,
    end_at          DATETIME(6)  NOT NULL,
    status          VARCHAR(20)  NOT NULL,
    source          VARCHAR(20)  NOT NULL,
    reason          VARCHAR(200) NULL,
    cancel_reason   VARCHAR(200) NULL,
    idempotency_key VARCHAR(100) CHARACTER SET ascii COLLATE ascii_bin NULL,
    request_hash    CHAR(64)     NULL,
    created_by      BINARY(16)   NULL COMMENT 'user; null when booked by the AI receptionist',
    reminder_due_at DATETIME(6)  NULL,
    created_at      DATETIME(6)  NOT NULL,
    updated_at      DATETIME(6)  NOT NULL,
    version         BIGINT       NOT NULL,
    active_start    DATETIME(6) GENERATED ALWAYS AS (CASE WHEN status = 'CANCELLED' THEN NULL ELSE start_at END) STORED,
    CONSTRAINT pk_appointments PRIMARY KEY (id),
    CONSTRAINT uk_appointments_tenant UNIQUE (hospital_id, id),
    CONSTRAINT uk_appointments_slot UNIQUE (doctor_id, active_start),
    CONSTRAINT uk_appointments_idempotency UNIQUE (hospital_id, idempotency_key),
    CONSTRAINT ck_appointments_range CHECK (start_at < end_at),
    CONSTRAINT fk_appointments_hospital FOREIGN KEY (hospital_id) REFERENCES hospitals (id),
    CONSTRAINT fk_appointments_patient FOREIGN KEY (hospital_id, patient_id) REFERENCES patients (hospital_id, id),
    CONSTRAINT fk_appointments_doctor FOREIGN KEY (hospital_id, doctor_id) REFERENCES doctors (hospital_id, id),
    CONSTRAINT fk_appointments_department FOREIGN KEY (hospital_id, department_id) REFERENCES departments (hospital_id, id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

CREATE INDEX ix_appointments_time ON appointments (hospital_id, start_at);
CREATE INDEX ix_appointments_reminder ON appointments (reminder_due_at);
