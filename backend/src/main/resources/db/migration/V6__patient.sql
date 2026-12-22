-- Patient records. Personal data: only what booking needs. Never log column values.
CREATE TABLE patients (
    id            BINARY(16)   NOT NULL,
    hospital_id   BINARY(16)   NOT NULL,
    full_name     VARCHAR(100) NOT NULL,
    phone         VARCHAR(16)  NOT NULL COMMENT 'E.164, e.g. +919876543210',
    email         VARCHAR(320) NULL COMMENT 'only for appointment messages',
    date_of_birth DATE         NULL,
    gender        VARCHAR(20)  NULL,
    notes         VARCHAR(500) NULL COMMENT 'administrative notes, not medical records',
    created_at    DATETIME(6)  NOT NULL,
    updated_at    DATETIME(6)  NOT NULL,
    version       BIGINT       NOT NULL,
    CONSTRAINT pk_patients PRIMARY KEY (id),
    CONSTRAINT uk_patients_tenant UNIQUE (hospital_id, id),
    CONSTRAINT uk_patients_phone UNIQUE (hospital_id, phone),
    CONSTRAINT fk_patients_hospital FOREIGN KEY (hospital_id) REFERENCES hospitals (id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

CREATE INDEX ix_patients_name ON patients (hospital_id, full_name);
