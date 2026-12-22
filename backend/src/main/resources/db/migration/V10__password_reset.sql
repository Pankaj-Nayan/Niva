-- Requests to choose a new password. Belongs to an account, like identity_refresh_tokens, and is
-- looked up before any tenant is known. token_hash stays empty until the e-mail is delivered.
CREATE TABLE identity_password_resets (
    id         BINARY(16)  NOT NULL,
    user_id    BINARY(16)  NOT NULL,
    token_hash CHAR(64)    CHARACTER SET ascii COLLATE ascii_bin NULL,
    created_at DATETIME(6) NOT NULL,
    expires_at DATETIME(6) NOT NULL,
    used_at    DATETIME(6) NULL,
    version    BIGINT      NOT NULL,
    CONSTRAINT pk_identity_password_resets PRIMARY KEY (id),
    CONSTRAINT uq_identity_password_resets_token UNIQUE (token_hash),
    CONSTRAINT fk_identity_password_resets_user FOREIGN KEY (user_id) REFERENCES identity_users (id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

CREATE INDEX ix_identity_password_resets_expires ON identity_password_resets (expires_at);
