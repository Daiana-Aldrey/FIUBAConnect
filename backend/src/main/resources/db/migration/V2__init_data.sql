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
