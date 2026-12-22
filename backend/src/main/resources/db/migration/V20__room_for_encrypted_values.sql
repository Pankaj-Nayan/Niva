-- Encrypted values are longer than the text. V21 encrypts what is stored, see EncryptPatientData.
ALTER TABLE patients
    MODIFY COLUMN email         VARCHAR(2000) NULL COMMENT 'encrypted; only for appointment messages',
    MODIFY COLUMN date_of_birth VARCHAR(100)  NULL COMMENT 'encrypted',
    MODIFY COLUMN gender        VARCHAR(100)  NULL COMMENT 'encrypted',
    MODIFY COLUMN notes         VARCHAR(3000) NULL COMMENT 'encrypted; administrative notes, not medical records';

ALTER TABLE appointments
    MODIFY COLUMN reason        VARCHAR(1200) NULL COMMENT 'encrypted',
    MODIFY COLUMN cancel_reason VARCHAR(1200) NULL COMMENT 'encrypted';

ALTER TABLE receptionist_sessions
    MODIFY COLUMN handoff_reason VARCHAR(1200) NULL COMMENT 'encrypted';

ALTER TABLE receptionist_messages
    MODIFY COLUMN content MEDIUMTEXT NOT NULL COMMENT 'encrypted';

ALTER TABLE receptionist_callbacks
    MODIFY COLUMN question VARCHAR(3000) NOT NULL COMMENT 'encrypted';

ALTER TABLE notifications
    MODIFY COLUMN recipient VARCHAR(2000) NOT NULL COMMENT 'encrypted',
    MODIFY COLUMN variables MEDIUMTEXT    NULL COMMENT 'encrypted';
