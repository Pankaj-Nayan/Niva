-- What a hospital has approved the AI receptionist to tell: timings, visiting rules, fees.
-- No personal data belongs here.
CREATE TABLE knowledge_documents (
    id          BINARY(16)   NOT NULL,
    hospital_id BINARY(16)   NOT NULL,
    title       VARCHAR(150) NOT NULL,
    topic       VARCHAR(20)  NOT NULL,
    content     TEXT         NOT NULL,
    updated_by  BINARY(16)   NOT NULL,
    created_at  DATETIME(6)  NOT NULL,
    updated_at  DATETIME(6)  NOT NULL,
    version     BIGINT       NOT NULL,
    CONSTRAINT pk_knowledge_documents PRIMARY KEY (id),
    CONSTRAINT uk_knowledge_documents_title UNIQUE (hospital_id, title),
    CONSTRAINT fk_knowledge_documents_hospital FOREIGN KEY (hospital_id) REFERENCES hospitals (id),
    CONSTRAINT fk_knowledge_documents_user FOREIGN KEY (updated_by) REFERENCES identity_users (id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;
