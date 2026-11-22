-- ============================================================================
-- V30__academic_subject_plan_semester.sql
-- Agrega el cuatrimestre del plan en el que se cursa cada materia obligatoria
-- (Plan 2023, Res. CD 526/2023, segundo ciclo: tercer a décimo cuatrimestre).
-- Las materias del CBC, las electivas y el Trabajo Integrador Final quedan en NULL.
-- Las instalaciones nuevas lo reciben por academic_catalog_2023.json.
-- ============================================================================

ALTER TABLE academic_subjects
    ADD COLUMN IF NOT EXISTS plan_semester SMALLINT;

UPDATE academic_subjects AS s
SET plan_semester = v.plan_semester
FROM (VALUES
    ('CB001', 3), ('TB021', 3), ('TB022', 3),
    ('CB002', 4), ('TB023', 4), ('CB100', 4),
    ('CB003', 5), ('TB024', 5), ('TA043', 5), ('TB025', 5),
    ('TA044', 6), ('CB051', 6), ('TA045', 6), ('TA046', 6),
    ('TA047', 7), ('TC017', 7), ('TB026', 7), ('TA048', 7),
    ('CB024', 8), ('TC018', 8), ('TA049', 8), ('TA050', 8),
    ('TA051', 9),
    ('TC019', 10)
) AS v(code, plan_semester)
WHERE s.career_code = '036'
  AND s.plan_code = '2023'
  AND s.code = v.code;
