-- Identificación del CBC y requisitos de CBC completo.
ALTER TABLE academic_subjects
    ADD COLUMN is_cbc BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN requires_cbc BOOLEAN NOT NULL DEFAULT FALSE;

-- Seis materias del CBC del Plan 2023 de Informática.
UPDATE academic_subjects
SET is_cbc = TRUE
WHERE career_code = '036'
  AND plan_code = '2023'
  AND code IN ('03', '24', '40', '62', '66', '90');

-- Materias que requieren créditos mínimos y CBC completo.
UPDATE academic_subjects
SET requires_cbc = TRUE
WHERE career_code = '036'
  AND plan_code = '2023'
  AND code IN ('P23-FIS', 'P23-EBT1', 'P23-TIF');
