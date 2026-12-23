-- Blood Finder. Blood banks come from a verified source file the hospital's admin imports; they are
-- public information. Volunteer donors are personal data: a donor's phone number is only given to a
-- verified caller if the donor agreed to it, and every time it is given is recorded.

CREATE TABLE blood_banks (
    id            BINARY(16)   NOT NULL,
    hospital_id   BINARY(16)   NOT NULL,
    name          VARCHAR(200) NOT NULL,
    address       VARCHAR(300) NOT NULL,
    district      VARCHAR(100) NOT NULL,
    phone         VARCHAR(30)  NULL COMMENT 'the bank''s public number',
    open_all_day  BOOLEAN      NOT NULL,
    source        VARCHAR(200) NOT NULL COMMENT 'the file the list came from',
    verified_on   DATE         NOT NULL COMMENT 'when the source last checked the entry',
    imported_at   DATETIME(6)  NOT NULL,
    imported_by   BINARY(16)   NOT NULL,
    CONSTRAINT pk_blood_banks PRIMARY KEY (id),
    CONSTRAINT fk_blood_banks_hospital FOREIGN KEY (hospital_id) REFERENCES hospitals (id),
    CONSTRAINT fk_blood_banks_imported_by FOREIGN KEY (imported_by) REFERENCES identity_users (id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

CREATE INDEX ix_blood_banks_district ON blood_banks (hospital_id, district);

CREATE TABLE blood_donors (
    id              BINARY(16)   NOT NULL,
    hospital_id     BINARY(16)   NOT NULL,
    full_name       VARCHAR(100) NOT NULL,
    phone           VARCHAR(16)  NOT NULL COMMENT 'E.164',
    blood_group     VARCHAR(12)  NOT NULL,
    district        VARCHAR(100) NOT NULL,
    share_phone     BOOLEAN      NOT NULL COMMENT 'the donor agreed that verified callers get the number',
    consent_at      DATETIME(6)  NOT NULL,
    consent_by      BINARY(16)   NULL COMMENT 'member of staff who recorded the consent; null: the donor',
    registered_at   DATETIME(6)  NOT NULL,
    withdrawn_at    DATETIME(6)  NULL,
    version         BIGINT       NOT NULL,
    CONSTRAINT pk_blood_donors PRIMARY KEY (id),
    CONSTRAINT uk_blood_donors_tenant UNIQUE (hospital_id, id),
    CONSTRAINT uk_blood_donors_phone UNIQUE (hospital_id, phone),
    CONSTRAINT fk_blood_donors_hospital FOREIGN KEY (hospital_id) REFERENCES hospitals (id),
    CONSTRAINT fk_blood_donors_consent_by FOREIGN KEY (consent_by) REFERENCES identity_users (id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

CREATE INDEX ix_blood_donors_search ON blood_donors (hospital_id, blood_group, district);

-- Each time a donor's number was given to a caller: for the limits, and so the donor can ask who got it.
CREATE TABLE blood_contact_reveals (
    id              BINARY(16)  NOT NULL,
    hospital_id     BINARY(16)  NOT NULL,
    donor_id        BINARY(16)  NOT NULL,
    requester_hash  CHAR(64)    NOT NULL COMMENT 'SHA-256 of the verified number that asked',
    revealed_at     DATETIME(6) NOT NULL,
    CONSTRAINT pk_blood_contact_reveals PRIMARY KEY (id),
    CONSTRAINT fk_blood_contact_reveals_donor FOREIGN KEY (hospital_id, donor_id)
        REFERENCES blood_donors (hospital_id, id) ON DELETE CASCADE
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

CREATE INDEX ix_blood_contact_reveals_requester ON blood_contact_reveals (hospital_id, requester_hash, revealed_at);
CREATE INDEX ix_blood_contact_reveals_donor ON blood_contact_reveals (hospital_id, donor_id, revealed_at);
