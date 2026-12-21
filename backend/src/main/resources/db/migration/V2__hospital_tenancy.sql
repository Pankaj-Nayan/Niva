-- Multi-tenancy foundation: hospitals are tenants; user accounts belong to a hospital
-- (except platform admins).

CREATE TABLE hospitals (
    id         BINARY(16)   NOT NULL,
    code       VARCHAR(50)  NOT NULL,
    name       VARCHAR(200) NOT NULL,
    status     VARCHAR(20)  NOT NULL,
    time_zone  VARCHAR(64)  NOT NULL,
    created_at DATETIME(6)  NOT NULL,
    updated_at DATETIME(6)  NOT NULL,
    version    BIGINT       NOT NULL,
    CONSTRAINT pk_hospitals PRIMARY KEY (id),
    CONSTRAINT uk_hospitals_code UNIQUE (code)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

ALTER TABLE identity_users
    ADD COLUMN hospital_id BINARY(16) NULL AFTER id,
    ADD CONSTRAINT fk_identity_users_hospital FOREIGN KEY (hospital_id) REFERENCES hospitals (id),
    ADD INDEX ix_identity_users_hospital (hospital_id);

-- Accounts created by the removed public self-registration (role USER) have no hospital and
-- therefore no valid place in the tenant model. Disable them and revoke their sessions instead
-- of deleting data. They map to a tenant role and cannot log in.
UPDATE identity_refresh_tokens t
    JOIN identity_users u ON u.id = t.user_id
SET t.revoked_at = UTC_TIMESTAMP(6)
WHERE u.role = 'USER' AND t.revoked_at IS NULL;

UPDATE identity_users
SET status = 'DISABLED', role = 'RECEPTIONIST', updated_at = UTC_TIMESTAMP(6)
WHERE role = 'USER';
