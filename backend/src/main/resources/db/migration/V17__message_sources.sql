-- The approved document an answer came from, as it was at that time.
ALTER TABLE receptionist_messages
    ADD COLUMN source_title VARCHAR(150)  NULL,
    ADD COLUMN source_quote VARCHAR(1000) NULL;
