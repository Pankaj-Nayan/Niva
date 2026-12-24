-- Why a masked phone number or date of birth was shown in full (action REVEALED).
ALTER TABLE access_log ADD COLUMN reason VARCHAR(30) NULL;
