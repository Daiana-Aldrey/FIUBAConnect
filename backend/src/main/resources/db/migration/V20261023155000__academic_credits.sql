-- Requisitos de créditos mínimos del Plan 2023.
ALTER TABLE academic_subjects
    ADD COLUMN credits INTEGER NOT NULL DEFAULT 0 CHECK (credits >= 0),
    ADD COLUMN min_approved_credits INTEGER NOT NULL DEFAULT 0 CHECK (min_approved_credits >= 0);
