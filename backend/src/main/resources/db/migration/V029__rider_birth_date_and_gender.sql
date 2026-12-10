-- Aadhaar cards carry date of birth and gender; onboarding now keeps them.
-- Both optional: existing riders and manual entries have neither.
ALTER TABLE riders
    ADD COLUMN date_of_birth DATE NULL,
    ADD COLUMN gender VARCHAR(12) NULL
        CONSTRAINT chk_riders_gender CHECK (gender IN ('MALE','FEMALE','TRANSGENDER'));
