-- ============================================================================
-- FIUBAConnect — Datos iniciales (squash del historial de migraciones)
-- ============================================================================
-- Estado final consolidado de los datos que las migraciones V20261016…V20261028
-- insertaban y modificaban en cada paso. Solo se conserva el resultado final:
--   * departamentos y carreras (seed original)
--   * academic_plans: un plan "sin identificar" por carrera + 1986 (deshabilitado)
--     + 2023; el catálogo del plan 1986 se insertaba y luego se borraba, así que
--     aquí no aparece (la fila de revisión huérfana se conserva por fidelidad)
--   * academic_catalog_reviews: 2023 verificado, 1986 pendiente
--   * academic_periods: único cuatrimestre sembrado (2026/2)
--
-- NO incluye:
--   * users (nacen del login)
--   * academic_subjects + academic_prerequisites: el catálogo del Plan 2023 lo
--     carga AcademicCatalogSeed desde academic_catalog_2023.json
--   * academic_events: los carga AcademicEventSeed desde
--     academic_events_2026.json
--   * course_sections: las comisiones las carga OfferTextRunner desde
--     oferta.txt (solo perfil dev)
--
-- REQUIERE BASE VACÍA: make reset && make boot
-- ============================================================================

-- ---------------------------------------------------------------------------
-- Estructura base: departamentos y carreras (carrera 036 = Informática)
-- ---------------------------------------------------------------------------

INSERT INTO departments (code, name) VALUES
    ('61', 'Departamento de Matemática'),
    ('81', 'Departamento de Matemática'),
    ('62', 'Departamento de Física'),
    ('82', 'Departamento de Física'),
    ('63', 'Departamento de Química'),
    ('83', 'Departamento de Química'),
    ('66', 'Departamento de Electrónica'),
    ('86', 'Departamento de Electrónica'),
    ('71', 'Departamento de Gestión / Computación / Áreas Técnicas'),
    ('91', 'Departamento de Gestión / Computación / Áreas Técnicas'),
    ('75', 'Departamento de Computación (Software e Informática)'),
    ('95', 'Departamento de Computación (Software e Informática)');

INSERT INTO careers (code, name, department_code) VALUES
    ('018', 'Licenciatura en Análisis de Sistemas', '75'),
    ('020', 'Ingeniería Civil', '71'),
    ('021', 'Ingeniería de Alimentos', '63'),
    ('022', 'Ingeniería Electricista / en Energía Eléctrica', '66'),
    ('023', 'Ingeniería Electrónica', '66'),
    ('024', 'Ingeniería en Agrimensura', '71'),
    ('025', 'Ingeniería Industrial', '71'),
    ('026', 'Ingeniería Mecánica', '71'),
    ('027', 'Ingeniería Naval y Mecánica', '71'),
    ('028', 'Ingeniería Química', '63'),
    ('035', 'Ingeniería en Petróleo', '71'),
    ('036', 'Ingeniería en Informática', '75'),
    ('090', 'Bioingeniería', '63');

-- ---------------------------------------------------------------------------
-- Planes de estudios
-- ---------------------------------------------------------------------------

INSERT INTO academic_plans (career_code, code, name) VALUES
    ('018', 'unassigned', 'Plan sin identificar'),
    ('020', 'unassigned', 'Plan sin identificar'),
    ('021', 'unassigned', 'Plan sin identificar'),
    ('022', 'unassigned', 'Plan sin identificar'),
    ('023', 'unassigned', 'Plan sin identificar'),
    ('024', 'unassigned', 'Plan sin identificar'),
    ('025', 'unassigned', 'Plan sin identificar'),
    ('026', 'unassigned', 'Plan sin identificar'),
    ('027', 'unassigned', 'Plan sin identificar'),
    ('028', 'unassigned', 'Plan sin identificar'),
    ('035', 'unassigned', 'Plan sin identificar'),
    ('036', 'unassigned', 'Plan sin identificar'),
    ('090', 'unassigned', 'Plan sin identificar'),
    ('036', '1986', 'Plan 1986'),
    ('036', '2023', 'Plan 2023');

UPDATE academic_plans SET enabled = FALSE
WHERE career_code = '036' AND code = '1986';

-- ---------------------------------------------------------------------------
-- Catálogo del Plan 2023 (53 materias + 94 correlatividades)
--
-- NO se siembra acá: lo carga AcademicCatalogSeed al arrancar desde
-- academic_catalog_2023.json (códigos de oferta, créditos, categorías y
-- correlatividades). Así el catálogo se puede corregir sin crear migraciones.
-- ---------------------------------------------------------------------------

-- ---------------------------------------------------------------------------
-- Revisión del catálogo
-- ---------------------------------------------------------------------------

INSERT INTO academic_catalog_reviews (career_code, plan_code, verified) VALUES
    ('036', '2023', TRUE),
    ('036', '1986', FALSE);

-- ---------------------------------------------------------------------------
-- Período académico vigente
-- ---------------------------------------------------------------------------

INSERT INTO academic_periods (year, semester, start_date, end_date)
VALUES (2026, 2, DATE '2026-08-01', DATE '2026-12-31')
ON CONFLICT (year, semester) DO NOTHING;

-- Ajustes finales del catálogo del Plan 2023.
UPDATE academic_subjects
SET total_hours = credits * 16
WHERE career_code = '036'
  AND plan_code = '2023'
  AND total_hours = 0;

UPDATE academic_subjects
SET requires_cbc = TRUE
WHERE career_code = '036'
  AND plan_code = '2023'
  AND code IN ('CB001', 'TB021', 'TB022', 'CB002');

DELETE FROM academic_prerequisites
WHERE career_code = '036'
  AND plan_code = '2023'
  AND subject_code IN ('CB001', 'TB021', 'TB022', 'CB002')
  AND required_code IN ('03', '24', '40', '62', '66', '90');

-- ---------------------------------------------------------------------------
-- Foros de prueba
--
-- Se mantienen como "Otros foros de FIUBA" porque no se vinculan a una
-- cursada del usuario. Sirven para probar navegación, filtros, publicaciones
-- y valoración desde una instalación local.
-- ---------------------------------------------------------------------------

INSERT INTO forum_subjects (code, name) VALUES
    ('TEST-ALGO', 'Algoritmos y Estructuras de Datos I'),
    ('TEST-BDD', 'Bases de Datos'),
    ('TEST-ARQ', 'Arquitectura de Computadoras'),
    ('TEST-GEST', 'Gestión del Desarrollo de Sistemas');

INSERT INTO professorships (subject_code, name) VALUES
    ('TEST-ALGO', 'Cátedra de prueba Algoritmos'),
    ('TEST-BDD', 'Cátedra de prueba Bases de Datos'),
    ('TEST-ARQ', 'Cátedra de prueba Arquitectura'),
    ('TEST-GEST', 'Cátedra de prueba Gestión');

INSERT INTO professorship_professors (professorship_id, professor_name)
SELECT id, professor_name
FROM (
    SELECT id, 'Docente de prueba Algoritmos' AS professor_name
    FROM professorships WHERE subject_code = 'TEST-ALGO'
    UNION ALL
    SELECT id, 'Docente de prueba Bases de Datos'
    FROM professorships WHERE subject_code = 'TEST-BDD'
    UNION ALL
    SELECT id, 'Docente de prueba Arquitectura'
    FROM professorships WHERE subject_code = 'TEST-ARQ'
    UNION ALL
    SELECT id, 'Docente de prueba Gestión'
    FROM professorships WHERE subject_code = 'TEST-GEST'
) AS test_professors;

INSERT INTO topics (subject_code, name, position) VALUES
    ('TEST-ALGO', 'Recursión', 1),
    ('TEST-ALGO', 'Estructuras lineales', 2),
    ('TEST-BDD', 'Modelo relacional', 1),
    ('TEST-BDD', 'SQL', 2),
    ('TEST-ARQ', 'Procesadores', 1),
    ('TEST-ARQ', 'Memoria', 2),
    ('TEST-GEST', 'Requerimientos', 1),
    ('TEST-GEST', 'Metodologías ágiles', 2);
