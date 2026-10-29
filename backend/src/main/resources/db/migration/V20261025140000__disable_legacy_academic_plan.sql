-- Conservar datos historicos sin ofrecer el Plan 1986.
ALTER TABLE academic_plans
    ADD COLUMN enabled BOOLEAN NOT NULL DEFAULT TRUE;

UPDATE academic_plans
SET enabled = FALSE
WHERE career_code = '036'
  AND code = '1986';
