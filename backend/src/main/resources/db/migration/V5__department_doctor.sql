-- Departments, doctor profiles and their availability. Composite foreign keys include the
-- hospital, so a row can never reference another hospital's data.

CREATE TABLE departments (
    id          BINARY(16)   NOT NULL,
    hospital_id BINARY(16)   NOT NULL,
    name        VARCHAR(100) NOT NULL,
    description VARCHAR(500) NULL,
    active      BIT(1)       NOT NULL,
    created_at  DATETIME(6)  NOT NULL,
    updated_at  DATETIME(6)  NOT NULL,
    version     BIGINT       NOT NULL,
    CONSTRAINT pk_departments PRIMARY KEY (id),
    CONSTRAINT uk_departments_tenant UNIQUE (hospital_id, id),
    CONSTRAINT uk_departments_name UNIQUE (hospital_id, name),
    CONSTRAINT fk_departments_hospital FOREIGN KEY (hospital_id) REFERENCES hospitals (id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

ALTER TABLE identity_invites
    ADD CONSTRAINT fk_identity_invites_department
        FOREIGN KEY (hospital_id, department_id) REFERENCES departments (hospital_id, id);

CREATE TABLE doctors (
    id                   BINARY(16)   NOT NULL,
    hospital_id          BINARY(16)   NOT NULL,
    department_id        BINARY(16)   NOT NULL,
    user_id              BINARY(16)   NULL,
    full_name            VARCHAR(100) NOT NULL,
    specialization       VARCHAR(100) NOT NULL,
    consultation_minutes INT          NOT NULL,
    active               BIT(1)       NOT NULL,
    created_at           DATETIME(6)  NOT NULL,
    updated_at           DATETIME(6)  NOT NULL,
    version              BIGINT       NOT NULL,
    CONSTRAINT pk_doctors PRIMARY KEY (id),
    CONSTRAINT uk_doctors_tenant UNIQUE (hospital_id, id),
    CONSTRAINT uk_doctors_user UNIQUE (user_id),
    CONSTRAINT fk_doctors_hospital FOREIGN KEY (hospital_id) REFERENCES hospitals (id),
    CONSTRAINT fk_doctors_department FOREIGN KEY (hospital_id, department_id) REFERENCES departments (hospital_id, id),
    CONSTRAINT fk_doctors_user FOREIGN KEY (user_id) REFERENCES identity_users (id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

-- Times are minutes after midnight in the hospital's time zone. Plain integers cannot be shifted
-- by JDBC time zone conversion.
CREATE TABLE doctor_availability_rules (
    id           BINARY(16)  NOT NULL,
    hospital_id  BINARY(16)  NOT NULL,
    doctor_id    BINARY(16)  NOT NULL,
    day_of_week  VARCHAR(10) NOT NULL,
    start_minute INT         NOT NULL,
    end_minute   INT         NOT NULL,
    CONSTRAINT pk_doctor_availability_rules PRIMARY KEY (id),
    CONSTRAINT ck_doctor_availability_rules_range CHECK (start_minute >= 0 AND start_minute < end_minute AND end_minute <= 1440),
    CONSTRAINT fk_doctor_availability_rules_doctor FOREIGN KEY (hospital_id, doctor_id)
        REFERENCES doctors (hospital_id, id) ON DELETE CASCADE
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

CREATE TABLE doctor_schedule_exceptions (
    id           BINARY(16)   NOT NULL,
    hospital_id  BINARY(16)   NOT NULL,
    doctor_id    BINARY(16)   NOT NULL,
    kind         VARCHAR(20)  NOT NULL,
    start_date   DATE         NOT NULL,
    end_date     DATE         NOT NULL,
    start_minute INT          NOT NULL,
    end_minute   INT          NOT NULL,
    reason       VARCHAR(200) NULL,
    created_at   DATETIME(6)  NOT NULL,
    CONSTRAINT pk_doctor_schedule_exceptions PRIMARY KEY (id),
    CONSTRAINT ck_doctor_schedule_exceptions_dates CHECK (start_date <= end_date),
    CONSTRAINT ck_doctor_schedule_exceptions_range CHECK (start_minute >= 0 AND start_minute < end_minute AND end_minute <= 1440),
    CONSTRAINT fk_doctor_schedule_exceptions_doctor FOREIGN KEY (hospital_id, doctor_id)
        REFERENCES doctors (hospital_id, id) ON DELETE CASCADE
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

CREATE INDEX ix_doctor_schedule_exceptions_dates ON doctor_schedule_exceptions (doctor_id, start_date, end_date);
