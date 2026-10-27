-- Clasificación de materias dentro de un plan de estudios.
-- Es informativa: las reglas de orientación y egreso
-- deben validarse e implementarse por separado.

ALTER TABLE academic_subjects
    ADD COLUMN category VARCHAR(100)
        NOT NULL DEFAULT 'Sin clasificar';

-- Clasificar las materias del CBC ya identificadas.
UPDATE academic_subjects
SET category = 'CBC'
WHERE is_cbc = TRUE;
