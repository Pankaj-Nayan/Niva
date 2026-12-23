-- Medicine reminders: what a doctor or nurse of the hospital told a patient to take, entered by
-- them, for the patient to see and mark as taken. Personal data: the medicine and instructions are
-- encrypted. Never log column values.
CREATE TABLE medicine_reminders (
    id            BINARY(16)    NOT NULL,
    hospital_id   BINARY(16)    NOT NULL,
    patient_id    BINARY(16)    NOT NULL,
    medicine      VARCHAR(1000) NOT NULL COMMENT 'encrypted',
    instructions  VARCHAR(2000) NULL COMMENT 'encrypted; as written by staff',
    times_of_day  VARCHAR(100)  NOT NULL COMMENT 'HH:mm, comma-separated, in the hospital time zone',
    start_date    DATE          NOT NULL,
    end_date      DATE          NOT NULL,
    created_by    BINARY(16)    NOT NULL,
    created_at    DATETIME(6)   NOT NULL,
    stopped_by    BINARY(16)    NULL,
    stopped_at    DATETIME(6)   NULL,
    version       BIGINT        NOT NULL,
    CONSTRAINT pk_medicine_reminders PRIMARY KEY (id),
    CONSTRAINT uk_medicine_reminders_tenant UNIQUE (hospital_id, id),
    CONSTRAINT fk_medicine_reminders_hospital FOREIGN KEY (hospital_id) REFERENCES hospitals (id),
    CONSTRAINT fk_medicine_reminders_patient FOREIGN KEY (hospital_id, patient_id) REFERENCES patients (hospital_id, id),
    CONSTRAINT fk_medicine_reminders_created_by FOREIGN KEY (created_by) REFERENCES identity_users (id),
    CONSTRAINT fk_medicine_reminders_stopped_by FOREIGN KEY (stopped_by) REFERENCES identity_users (id),
    CONSTRAINT ck_medicine_reminders_dates CHECK (end_date >= start_date)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

CREATE INDEX ix_medicine_reminders_patient ON medicine_reminders (hospital_id, patient_id, end_date);

-- A dose the patient marked as taken. Only the patient marks doses.
CREATE TABLE medicine_doses_taken (
    id           BINARY(16)  NOT NULL,
    hospital_id  BINARY(16)  NOT NULL,
    reminder_id  BINARY(16)  NOT NULL,
    due_at       DATETIME(6) NOT NULL,
    taken_at     DATETIME(6) NOT NULL,
    CONSTRAINT pk_medicine_doses_taken PRIMARY KEY (id),
    CONSTRAINT uk_medicine_doses_taken UNIQUE (reminder_id, due_at),
    CONSTRAINT fk_medicine_doses_taken_reminder FOREIGN KEY (hospital_id, reminder_id)
        REFERENCES medicine_reminders (hospital_id, id) ON DELETE CASCADE
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;
