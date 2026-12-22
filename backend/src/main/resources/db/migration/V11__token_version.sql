-- Part of every access token. Raising it makes all tokens issued before invalid at once.
ALTER TABLE identity_users
    ADD COLUMN token_version INT NOT NULL DEFAULT 0;
