-- Hospital contact details and staff invites.

ALTER TABLE hospitals
    ADD COLUMN contact_email VARCHAR(320) NULL AFTER name;

-- Only the SHA-256 hash of the invite token is stored. department_id gets its foreign key when
-- the departments table is created.
CREATE TABLE identity_invites (
    id            BINARY(16)   NOT NULL,
    hospital_id   BINARY(16)   NOT NULL,
    email         VARCHAR(320) NOT NULL,
    role          VARCHAR(20)  NOT NULL,
    department_id BINARY(16)   NULL,
    token_hash    CHAR(64)     NOT NULL,
    expires_at    DATETIME(6)  NOT NULL,
    accepted_at   DATETIME(6)  NULL,
    revoked_at    DATETIME(6)  NULL,
    invited_by    BINARY(16)   NOT NULL,
    created_at    DATETIME(6)  NOT NULL,
    updated_at    DATETIME(6)  NOT NULL,
    version       BIGINT       NOT NULL,
    CONSTRAINT pk_identity_invites PRIMARY KEY (id),
    CONSTRAINT uk_identity_invites_token UNIQUE (token_hash),
    CONSTRAINT fk_identity_invites_hospital FOREIGN KEY (hospital_id) REFERENCES hospitals (id),
    CONSTRAINT fk_identity_invites_invited_by FOREIGN KEY (invited_by) REFERENCES identity_users (id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

CREATE INDEX ix_identity_invites_hospital_email ON identity_invites (hospital_id, email);
