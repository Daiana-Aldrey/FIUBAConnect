-- El plan de la oferta académica se llamaba DEV-2026; pasa a llamarse 2023.
-- Bases que corrieron las migraciones de datos hardcodeados (ya eliminadas) tienen otro
-- plan '2023' con materias de prueba: se borra antes para no chocar con el nombre.
DELETE FROM course_sections
WHERE subject_id IN (
    SELECT s.id FROM subjects s
    JOIN study_plans sp ON sp.id = s.study_plan_id
    WHERE sp.code = '2023'
)
AND EXISTS (SELECT 1 FROM study_plans WHERE code = 'DEV-2026');

DELETE FROM subjects
WHERE study_plan_id IN (SELECT id FROM study_plans WHERE code = '2023')
  AND EXISTS (SELECT 1 FROM study_plans WHERE code = 'DEV-2026');

DELETE FROM study_plans
WHERE code = '2023'
  AND EXISTS (SELECT 1 FROM study_plans WHERE code = 'DEV-2026');

UPDATE study_plans
SET code = '2023', name = 'Plan 2023'
WHERE code = 'DEV-2026';
