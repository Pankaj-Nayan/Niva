-- Second login step (TOTP). Belongs to an account, so like identity_refresh_tokens it has no tenant.
CREATE TABLE identity_mfa (
    user_id        BINARY(16)   NOT NULL,
    secret         VARCHAR(200) CHARACTER SET ascii COLLATE ascii_bin NOT NULL, -- encrypted
    created_at     DATETIME(6)  NOT NULL,
    confirmed_at   DATETIME(6)  NULL,
    last_used_step BIGINT       NOT NULL, -- a code works once
    CONSTRAINT pk_identity_mfa PRIMARY KEY (user_id),
    CONSTRAINT fk_identity_mfa_user FOREIGN KEY (user_id) REFERENCES identity_users (id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

CREATE TABLE identity_mfa_recovery_codes (
    code_hash CHAR(64)   CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    user_id   BINARY(16) NOT NULL,
    CONSTRAINT pk_identity_mfa_recovery_codes PRIMARY KEY (user_id, code_hash),
    CONSTRAINT fk_identity_mfa_recovery_codes_user FOREIGN KEY (user_id) REFERENCES identity_mfa (user_id) ON DELETE CASCADE
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;
