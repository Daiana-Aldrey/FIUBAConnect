-- 75.43 Redes de Computadoras: comisiones 01 y 02, en Paseo Colón, presenciales.
-- Comisión 01: Martes y Viernes de 19:00 a 22:00.
-- Comisión 02: Jueves y Viernes de 19:00 a 22:00.

-- Ids resueltos por subconsulta para no depender de valores fijos de secuencia.
-- 1. Insertar comisiones (idempotente: si ya existen, no hace nada).
INSERT INTO course_sections (subject_id, academic_period_id, course_code, capacity, campus, modality)
SELECT sub.id, per.id, com.code, 0, 'PASEO_COLON', 'PRESENCIAL'
  FROM (VALUES ('01'), ('02')) AS com(code)
  CROSS JOIN (SELECT s.id FROM subjects s WHERE s.department_code = '75' AND s.code = '43' LIMIT 1) sub
  CROSS JOIN (SELECT p.id FROM academic_periods p WHERE p.year = 2026 AND p.semester = 2 LIMIT 1) per
 WHERE NOT EXISTS (
       SELECT 1 FROM course_sections cs
        WHERE cs.subject_id = sub.id AND cs.academic_period_id = per.id AND cs.course_code = com.code
   )
ON CONFLICT (subject_id, academic_period_id, course_code) DO NOTHING;

-- 2. Insertar horarios asociados (solo si la comisión no tiene horarios cargados).
INSERT INTO section_schedules (section_id, day_of_week, start_time, end_time, class_type)
SELECT section.id, schedule.day_of_week, schedule.start_time, schedule.end_time, 'CLASE'
  FROM course_sections section
  JOIN (VALUES
    ('01', 'TUESDAY',  TIME '19:00', TIME '22:00'),
    ('01', 'FRIDAY',   TIME '19:00', TIME '22:00'),
    ('02', 'THURSDAY', TIME '19:00', TIME '22:00'),
    ('02', 'FRIDAY',   TIME '19:00', TIME '22:00')
  ) AS schedule(course_code, day_of_week, start_time, end_time)
    ON schedule.course_code = section.course_code
 WHERE section.subject_id = (SELECT s.id FROM subjects s WHERE s.department_code = '75' AND s.code = '43' LIMIT 1)
   AND section.academic_period_id = (SELECT p.id FROM academic_periods p WHERE p.year = 2026 AND p.semester = 2 LIMIT 1)
   AND NOT EXISTS (
       SELECT 1 FROM section_schedules ss WHERE ss.section_id = section.id
   );

-- 3. Usuario peer de prueba (nunca inicia sesión: solo aporta la solicitud inversa y su contacto).
--    Sin id fijo: el lo asigna la secuencia, así no se desfasa users_id_seq.
INSERT INTO users (google_id, created_at, updated_at, onboarding_completed)
VALUES ('peer-exchange@fi.uba.ar', now(), now(), true)
ON CONFLICT (google_id) DO NOTHING;

-- 4. Datos personales del peer: es el contacto que se libera cuando ambos aceptan.
INSERT INTO personal_data (user_id, institutional_email, first_name, last_name, career_code)
SELECT u.id, 'peer-exchange@fi.uba.ar', 'Ana', 'Pérez', '036'
  FROM users u
 WHERE u.google_id = 'peer-exchange@fi.uba.ar'
   AND NOT EXISTS (SELECT 1 FROM personal_data pd WHERE pd.user_id = u.id);

-- 5. Solicitud inversa del peer: tiene la comisión 01 y quiere la 02.
--    Queda PENDING con accepted_at seteado (el peer ya aceptó), para que cuando el
--    usuario real publique 02 -> 01 se arme el match y al aceptar se libere el contacto.
INSERT INTO exchange_requests (user_id, subject_id, academic_period_id, from_section_id, to_section_id, status, accepted_at)
SELECT u.id,
       (SELECT s.id FROM subjects s WHERE s.department_code = '75' AND s.code = '43' LIMIT 1),
       (SELECT p.id FROM academic_periods p WHERE p.year = 2026 AND p.semester = 2 LIMIT 1),
       s1.id, s2.id, 'PENDING', now()
  FROM users u
  JOIN course_sections s1
    ON s1.subject_id = (SELECT s.id FROM subjects s WHERE s.department_code = '75' AND s.code = '43' LIMIT 1)
   AND s1.academic_period_id = (SELECT p.id FROM academic_periods p WHERE p.year = 2026 AND p.semester = 2 LIMIT 1)
   AND s1.course_code = '01'
  JOIN course_sections s2
    ON s2.subject_id = s1.subject_id
   AND s2.academic_period_id = s1.academic_period_id
   AND s2.course_code = '02'
 WHERE u.google_id = 'peer-exchange@fi.uba.ar'
   AND NOT EXISTS (
       SELECT 1 FROM exchange_requests er
        WHERE er.user_id = u.id
          AND er.subject_id = s1.subject_id
          AND er.academic_period_id = s1.academic_period_id
   );
