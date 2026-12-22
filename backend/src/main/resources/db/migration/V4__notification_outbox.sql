-- Outbox and delivery log. Rows are written in the transaction of the business change they
-- announce. variables holds template values (JSON) and is cleared once the row is finished.
CREATE TABLE notifications (
    id              BINARY(16)   NOT NULL,
    hospital_id     BINARY(16)   NOT NULL,
    channel         VARCHAR(20)  NOT NULL,
    template        VARCHAR(40)  NOT NULL,
    recipient       VARCHAR(320) NOT NULL,
    reference_id    BINARY(16)   NOT NULL,
    variables       TEXT         NULL,
    status          VARCHAR(20)  NOT NULL,
    attempts        INT          NOT NULL,
    next_attempt_at DATETIME(6)  NOT NULL,
    sent_at         DATETIME(6)  NULL,
    last_error      VARCHAR(200) NULL,
    created_at      DATETIME(6)  NOT NULL,
    updated_at      DATETIME(6)  NOT NULL,
    version         BIGINT       NOT NULL,
    CONSTRAINT pk_notifications PRIMARY KEY (id),
    CONSTRAINT fk_notifications_hospital FOREIGN KEY (hospital_id) REFERENCES hospitals (id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

CREATE INDEX ix_notifications_due ON notifications (status, next_attempt_at);
CREATE INDEX ix_notifications_reference ON notifications (hospital_id, reference_id);
