-- 20261024150000: split subject code and seed plan 2023
-- Inserta el Plan 2023 para Ingeniería en Informática y las 17 materias del departamento 75 (Computación).
-- El campo `code` guarda solo la parte numérica (ej. '01', '43'); el código completo '75.01' se deriva
-- en la entidad como department.getCode() + "." + number.

-- 1. Plan 2023 (obtiene career_id de la tabla careers)
INSERT INTO study_plans (career_id, code, name, is_active)
SELECT c.id, '2023', 'Plan 2023', true
FROM careers c
WHERE c.code = '036'
ON CONFLICT (career_id, code) DO NOTHING;

-- 2. Materias del departamento 75 (code guarda solo la parte numérica)
INSERT INTO subjects (study_plan_id, code, name, department_code)
SELECT sp.id, '01',  'Computación',                            '75' FROM study_plans sp WHERE sp.code = '2023'
ON CONFLICT (study_plan_id, code) DO NOTHING;

INSERT INTO subjects (study_plan_id, code, name, department_code)
SELECT sp.id, '02',  'Algoritmos y Programación I',            '75' FROM study_plans sp WHERE sp.code = '2023'
ON CONFLICT (study_plan_id, code) DO NOTHING;

INSERT INTO subjects (study_plan_id, code, name, department_code)
SELECT sp.id, '03',  'Organización del Computador',            '75' FROM study_plans sp WHERE sp.code = '2023'
ON CONFLICT (study_plan_id, code) DO NOTHING;

INSERT INTO subjects (study_plan_id, code, name, department_code)
SELECT sp.id, '04',  'Algoritmos y Programación II',           '75' FROM study_plans sp WHERE sp.code = '2023'
ON CONFLICT (study_plan_id, code) DO NOTHING;

INSERT INTO subjects (study_plan_id, code, name, department_code)
SELECT sp.id, '06',  'Teoría de Lenguajes / Compiladores',     '75' FROM study_plans sp WHERE sp.code = '2023'
ON CONFLICT (study_plan_id, code) DO NOTHING;

INSERT INTO subjects (study_plan_id, code, name, department_code)
SELECT sp.id, '07',  'Algoritmos y Programación III',          '75' FROM study_plans sp WHERE sp.code = '2023'
ON CONFLICT (study_plan_id, code) DO NOTHING;

INSERT INTO subjects (study_plan_id, code, name, department_code)
SELECT sp.id, '08',  'Organización de Datos',                  '75' FROM study_plans sp WHERE sp.code = '2023'
ON CONFLICT (study_plan_id, code) DO NOTHING;

INSERT INTO subjects (study_plan_id, code, name, department_code)
SELECT sp.id, '12',  'Análisis Numérico I / Modelación Numérica','75' FROM study_plans sp WHERE sp.code = '2023'
ON CONFLICT (study_plan_id, code) DO NOTHING;

INSERT INTO subjects (study_plan_id, code, name, department_code)
SELECT sp.id, '15',  'Bases de Datos',                         '75' FROM study_plans sp WHERE sp.code = '2023'
ON CONFLICT (study_plan_id, code) DO NOTHING;

INSERT INTO subjects (study_plan_id, code, name, department_code)
SELECT sp.id, '18',  'Administración y Control de Proyectos / Proyectos Informáticos','75' FROM study_plans sp WHERE sp.code = '2023'
ON CONFLICT (study_plan_id, code) DO NOTHING;

INSERT INTO subjects (study_plan_id, code, name, department_code)
SELECT sp.id, '24',  'Teoría de la Programación / Teoría del Lenguaje','75' FROM study_plans sp WHERE sp.code = '2023'
ON CONFLICT (study_plan_id, code) DO NOTHING;

INSERT INTO subjects (study_plan_id, code, name, department_code)
SELECT sp.id, '26',  'Simulación',                             '75' FROM study_plans sp WHERE sp.code = '2023'
ON CONFLICT (study_plan_id, code) DO NOTHING;

INSERT INTO subjects (study_plan_id, code, name, department_code)
SELECT sp.id, '29',  'Teoría de Algoritmos',                   '75' FROM study_plans sp WHERE sp.code = '2023'
ON CONFLICT (study_plan_id, code) DO NOTHING;

INSERT INTO subjects (study_plan_id, code, name, department_code)
SELECT sp.id, '42',  'Taller de Programación I',               '75' FROM study_plans sp WHERE sp.code = '2023'
ON CONFLICT (study_plan_id, code) DO NOTHING;

INSERT INTO subjects (study_plan_id, code, name, department_code)
SELECT sp.id, '43',  'Redes de Computadoras',                  '75' FROM study_plans sp WHERE sp.code = '2023'
ON CONFLICT (study_plan_id, code) DO NOTHING;

INSERT INTO subjects (study_plan_id, code, name, department_code)
SELECT sp.id, '59',  'Técnicas de Programación Concurrente',   '75' FROM study_plans sp WHERE sp.code = '2023'
ON CONFLICT (study_plan_id, code) DO NOTHING;

INSERT INTO subjects (study_plan_id, code, name, department_code)
SELECT sp.id, '71',  'Seminario de Ingeniería en Informática', '75' FROM study_plans sp WHERE sp.code = '2023'
ON CONFLICT (study_plan_id, code) DO NOTHING;