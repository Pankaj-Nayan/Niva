-- Conversations that patients start on WhatsApp or Telegram, answered by the same assistant as on the website.

-- A Telegram bot's token, and the secret Telegram sends back with every update, both encrypted.
ALTER TABLE messaging_channels
    ADD COLUMN secret         VARCHAR(1000) NULL COMMENT 'encrypted; Telegram: the bot token' AFTER address,
    ADD COLUMN webhook_secret VARCHAR(500)  NULL COMMENT 'encrypted; Telegram: checks that updates come from Telegram' AFTER secret;

-- Where a conversation came from: the website or a messenger. Messenger conversations are patient conversations
-- (channel PATIENT) for every check of the assistant's tools.
ALTER TABLE receptionist_sessions
    ADD COLUMN medium VARCHAR(20) NOT NULL DEFAULT 'WEB' AFTER channel;

-- One per WhatsApp number or Telegram chat and hospital.
CREATE TABLE messenger_chats (
    id              BINARY(16)   NOT NULL,
    hospital_id     BINARY(16)   NOT NULL,
    medium          VARCHAR(20)  NOT NULL,
    chat_key        CHAR(64)     NOT NULL COMMENT 'SHA-256 of the number or chat id, to find the chat',
    address         VARCHAR(500) NOT NULL COMMENT 'encrypted; where replies go',
    verified_phone  VARCHAR(500) NULL COMMENT 'encrypted; WhatsApp: the sender; Telegram: once the user shared it',
    phone_hash      CHAR(64)     NULL COMMENT 'SHA-256 of verified_phone, to export and erase a patient''s chats',
    language        VARCHAR(20)  NOT NULL,
    consented_at    DATETIME(6)  NULL,
    session_id      BINARY(16)   NULL COMMENT 'the current conversation',
    created_at      DATETIME(6)  NOT NULL,
    last_message_at DATETIME(6)  NOT NULL,
    version         BIGINT       NOT NULL,
    CONSTRAINT pk_messenger_chats PRIMARY KEY (id),
    CONSTRAINT uk_messenger_chats_tenant UNIQUE (hospital_id, id),
    CONSTRAINT uk_messenger_chats_key UNIQUE (hospital_id, medium, chat_key),
    CONSTRAINT fk_messenger_chats_hospital FOREIGN KEY (hospital_id) REFERENCES hospitals (id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

-- Messages as they arrive, answered in order by a scheduled worker. The text is deleted once answered.
CREATE TABLE messenger_inbox (
    id                  BINARY(16)   NOT NULL,
    hospital_id         BINARY(16)   NOT NULL,
    chat_id             BINARY(16)   NOT NULL,
    provider_message_id VARCHAR(100) NOT NULL COMMENT 'Twilio MessageSid or Telegram update_id: a repeat is ignored',
    kind                VARCHAR(20)  NOT NULL COMMENT 'TEXT, or CONTACT when a Telegram user shared their number',
    content             TEXT         NULL COMMENT 'encrypted; null once answered',
    status              VARCHAR(20)  NOT NULL,
    attempts            INT          NOT NULL,
    next_attempt_at     DATETIME(6)  NOT NULL,
    received_at         DATETIME(6)  NOT NULL,
    processed_at        DATETIME(6)  NULL,
    version             BIGINT       NOT NULL,
    CONSTRAINT pk_messenger_inbox PRIMARY KEY (id),
    CONSTRAINT uk_messenger_inbox_message UNIQUE (hospital_id, chat_id, provider_message_id),
    CONSTRAINT fk_messenger_inbox_chat FOREIGN KEY (hospital_id, chat_id) REFERENCES messenger_chats (hospital_id, id)
        ON DELETE CASCADE
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

CREATE INDEX ix_messenger_chats_phone ON messenger_chats (hospital_id, phone_hash);
CREATE INDEX ix_messenger_inbox_due ON messenger_inbox (status, next_attempt_at);
