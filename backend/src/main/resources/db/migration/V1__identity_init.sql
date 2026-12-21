-- Identity module: user accounts and refresh-token families.
-- Tables are prefixed with the owning module name.

CREATE TABLE identity_users (
    id            BINARY(16)   NOT NULL,
    email         VARCHAR(320) NOT NULL,
    password_hash VARCHAR(100) NOT NULL,
    display_name  VARCHAR(100) NOT NULL,
    role          VARCHAR(20)  NOT NULL,
    status        VARCHAR(20)  NOT NULL,
    created_at    DATETIME(6)  NOT NULL,
    updated_at    DATETIME(6)  NOT NULL,
    version       BIGINT       NOT NULL,
    CONSTRAINT pk_identity_users PRIMARY KEY (id),
    CONSTRAINT uk_identity_users_email UNIQUE (email)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

CREATE TABLE identity_refresh_tokens (
    id         BINARY(16)  NOT NULL,
    user_id    BINARY(16)  NOT NULL,
    family_id  BINARY(16)  NOT NULL,
    token_hash CHAR(64)    NOT NULL,
    created_at DATETIME(6) NOT NULL,
    expires_at DATETIME(6) NOT NULL,
    revoked_at DATETIME(6) NULL,
    version    BIGINT      NOT NULL,
    CONSTRAINT pk_identity_refresh_tokens PRIMARY KEY (id),
    CONSTRAINT uk_identity_refresh_tokens_hash UNIQUE (token_hash),
    CONSTRAINT fk_identity_refresh_tokens_user FOREIGN KEY (user_id) REFERENCES identity_users (id) ON DELETE CASCADE
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

CREATE INDEX ix_identity_refresh_tokens_family ON identity_refresh_tokens (family_id);
CREATE INDEX ix_identity_refresh_tokens_user ON identity_refresh_tokens (user_id);
