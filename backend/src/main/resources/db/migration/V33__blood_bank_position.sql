-- Where a blood bank is, if its source file says so: for the distance and the way there. The page works out the
-- distance on the visitor's device; no visitor's position is sent to the server or stored.
ALTER TABLE blood_banks
    ADD COLUMN latitude  DECIMAL(9, 6) NULL COMMENT 'WGS 84 degrees; null: not in the source',
    ADD COLUMN longitude DECIMAL(9, 6) NULL COMMENT 'given with the latitude or not at all',
    ADD CONSTRAINT ck_blood_banks_position CHECK (
        (latitude IS NULL AND longitude IS NULL)
        OR (latitude BETWEEN -90 AND 90 AND longitude BETWEEN -180 AND 180));
