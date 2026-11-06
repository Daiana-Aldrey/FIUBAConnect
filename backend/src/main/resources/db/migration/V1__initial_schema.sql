-- ============================================================================
-- FIUBAConnect — Esquema consolidado (squash del historial de migraciones)
-- ============================================================================
-- Reemplaza el historial completo de migraciones V1–V14. Contiene el estado
-- final de las tablas, datos iniciales y datos demo necesarios para una base
-- nueva. El catálogo del Plan 2023 lo carga AcademicCatalogSeed desde
-- academic_catalog_2023.json.
--
-- Modelo unificado de materias (sprint 4): existe UNA sola tabla de materias,
-- academic_subjects, identificada por la fila surrogate `id`. Las comisiones
-- (course_sections) y las publicaciones de intercambio (exchange_requests)
-- apuntan a esa fila. Se eliminaron las tablas duplicadas `subjects` y
-- `study_plans` (reemplazadas por academic_subjects + academic_plans).
--
-- Incluye dos mejoras respecto del historial, acordadas en la auditoría del
-- sprint 3:
--   * Los índices y CHECK de exchange que existían solo en una migración que
--     quedó fuera de git (única variante de exchange_requests/exchange_matches).
--   * Índices que faltaban en columnas FK (Postgres no los crea solo).
--
-- REQUIERE BASE VACÍA: make reset && make boot
-- El esquema de foros también está consolidado en esta migración.
-- ============================================================================


-- ============================================================================
-- Identidad y perfil
-- ============================================================================

CREATE TABLE users (
    id                   BIGSERIAL    PRIMARY KEY,
    google_id            VARCHAR(255) NOT NULL UNIQUE,   -- claim "sub" de Google (no cambia nunca)
    onboarding_completed BOOLEAN      NOT NULL DEFAULT FALSE,
    created_at           TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at           TIMESTAMPTZ  NOT NULL DEFAULT now()
);

CREATE TABLE departments (
    code VARCHAR(2)    PRIMARY KEY,
    name VARCHAR(100)  NOT NULL
);

-- code es la PK; id existe solo como identificador numérico estable de la
-- entidad Career (ya no tiene consumidores entre las FK de oferta).
CREATE TABLE careers (
    code            VARCHAR(3)   PRIMARY KEY,
    id              BIGSERIAL,
    name            VARCHAR(150) NOT NULL UNIQUE,
    department_code VARCHAR(2)   NOT NULL REFERENCES departments(code),
    CONSTRAINT careers_id_key UNIQUE (id)
);

CREATE TABLE personal_data (
    id                  BIGSERIAL   PRIMARY KEY,
    user_id             BIGINT       NOT NULL UNIQUE REFERENCES users(id) ON DELETE CASCADE,
    institutional_email VARCHAR(255) NOT NULL UNIQUE,
    padron              VARCHAR(30),
    first_name          VARCHAR(30),
    last_name           VARCHAR(30),
    career_code         VARCHAR(3) REFERENCES careers(code),
    phone               VARCHAR(30),
    bio                 VARCHAR(300),
    avatar_url          VARCHAR(500)
);

CREATE TABLE social_networks (
    id               BIGSERIAL  PRIMARY KEY,
    personal_data_id BIGINT      NOT NULL REFERENCES personal_data(id) ON DELETE CASCADE,
    name             VARCHAR(50)  NOT NULL,
    url              VARCHAR(500) NOT NULL
);

CREATE INDEX idx_social_networks_personal_data
    ON social_networks (personal_data_id);

CREATE TABLE preferences (
    id         BIGSERIAL   PRIMARY KEY,
    user_id    BIGINT      NOT NULL UNIQUE REFERENCES users(id) ON DELETE CASCADE,
    campus     VARCHAR(20) NOT NULL CHECK (campus IN ('PASEO_COLON', 'LAS_HERAS')),
    shift      VARCHAR(10) NOT NULL CHECK (shift IN ('MANANA', 'TARDE', 'NOCHE')),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE interests (
    id         BIGSERIAL   PRIMARY KEY,
    user_id    BIGINT      NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    interest   VARCHAR(30) NOT NULL CHECK (interest IN (
                   'DEPORTES', 'PROYECTOS', 'TUTORIAS', 'DESARROLLO',
                   'INVESTIGACION', 'CULTURA', 'EMPRENDIMIENTOS', 'IDIOMAS')),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    UNIQUE (user_id, interest)
);


-- ============================================================================
-- Calendario académico y agenda personal
-- ============================================================================

CREATE TABLE academic_events (
    id          BIGSERIAL    PRIMARY KEY,
    title       VARCHAR(200) NOT NULL,
    description TEXT         NOT NULL DEFAULT '',
    start_date  DATE         NOT NULL,
    end_date    DATE         NOT NULL,
    category    VARCHAR(50)  NOT NULL CHECK (category IN (
                    'CLASES', 'EXAMENES', 'INTEGRADORAS', 'INSCRIPCIONES',
                    'TRAMITES', 'CURSOS_VERANO', 'CHARLAS', 'ACTIVIDADES')),
    start_time  TIME,              -- NULL = evento de todo el día
    end_time    TIME,
    created_at  TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT academic_events_dates_order CHECK (end_date >= start_date)
);

CREATE INDEX idx_academic_events_dates ON academic_events (start_date, end_date);
CREATE INDEX idx_academic_events_category ON academic_events (category);

-- Agenda personal: snapshot desnormalizado de academic_events al momento de
-- guardar, más eventos creados por el usuario (academic_event_id NULL).
CREATE TABLE user_events (
    id                BIGSERIAL    PRIMARY KEY,
    user_id           BIGINT       NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    academic_event_id BIGINT       REFERENCES academic_events(id) ON DELETE CASCADE,
    title             VARCHAR(200) NOT NULL,
    description       TEXT         NOT NULL,
    start_date        DATE         NOT NULL,
    end_date          DATE         NOT NULL,
    category          VARCHAR(50)  NOT NULL,
    color             VARCHAR(20)  NOT NULL,
    start_time        TIME,
    end_time          TIME,
    created_at        TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT user_events_dates_order CHECK (end_date >= start_date),
    UNIQUE (user_id, academic_event_id)
);

CREATE INDEX idx_user_events_user ON user_events (user_id);
CREATE INDEX idx_user_events_user_dates
    ON user_events (user_id, start_date, end_date);


-- ============================================================================
-- Estado académico: catálogo de planes, materias, correlatividades y progreso
-- ============================================================================

CREATE TABLE academic_plans (
    career_code VARCHAR(3)   NOT NULL REFERENCES careers(code),
    code        VARCHAR(20)  NOT NULL,
    name        VARCHAR(100) NOT NULL,
    enabled     BOOLEAN      NOT NULL DEFAULT TRUE,
    PRIMARY KEY (career_code, code)
);

-- Tabla única de materias. La identidad natural es (career, plan, code); `id`
-- es la fila surrogate a la que apuntan course_sections y exchange_requests.
-- El seed de datos es AcademicCatalogSeed (academic_catalog_2023.json).
CREATE TABLE academic_subjects (
    id                   BIGSERIAL,
    career_code          VARCHAR(3)   NOT NULL REFERENCES careers(code),
    plan_code            VARCHAR(20)  NOT NULL,
    code                 VARCHAR(20)  NOT NULL,
    name                 VARCHAR(160) NOT NULL,
    credits              INTEGER      NOT NULL DEFAULT 0 CHECK (credits >= 0),
    min_approved_credits INTEGER      NOT NULL DEFAULT 0 CHECK (min_approved_credits >= 0),
    is_cbc               BOOLEAN      NOT NULL DEFAULT FALSE,
    requires_cbc         BOOLEAN      NOT NULL DEFAULT FALSE,
    total_hours          INTEGER      NOT NULL DEFAULT 0 CHECK (total_hours >= 0),
    category             VARCHAR(100) NOT NULL DEFAULT 'Sin clasificar',
    PRIMARY KEY (career_code, plan_code, code),
    UNIQUE (id),
    FOREIGN KEY (career_code, plan_code)
        REFERENCES academic_plans (career_code, code)
);

CREATE TABLE academic_prerequisites (
    career_code   VARCHAR(3)  NOT NULL,
    plan_code     VARCHAR(20) NOT NULL,
    subject_code  VARCHAR(20) NOT NULL,
    required_code VARCHAR(20) NOT NULL,
    PRIMARY KEY (career_code, plan_code, subject_code, required_code),
    FOREIGN KEY (career_code, plan_code, subject_code)
        REFERENCES academic_subjects (career_code, plan_code, code),
    FOREIGN KEY (career_code, plan_code, required_code)
        REFERENCES academic_subjects (career_code, plan_code, code),
    CHECK (subject_code <> required_code)
);

CREATE TABLE academic_approved_subjects (
    user_id      BIGINT      NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    career_code  VARCHAR(3)  NOT NULL,
    plan_code    VARCHAR(20) NOT NULL,
    subject_code VARCHAR(20) NOT NULL,
    grade        SMALLINT    CHECK (grade BETWEEN 4 AND 10),
    approved_on  DATE,
    PRIMARY KEY (user_id, career_code, plan_code, subject_code),
    FOREIGN KEY (career_code, plan_code, subject_code)
        REFERENCES academic_subjects (career_code, plan_code, code)
);

CREATE TABLE academic_catalog_reviews (
    career_code VARCHAR(3)  NOT NULL,
    plan_code   VARCHAR(20) NOT NULL,
    verified    BOOLEAN     NOT NULL DEFAULT FALSE,
    PRIMARY KEY (career_code, plan_code),
    FOREIGN KEY (career_code, plan_code)
        REFERENCES academic_plans (career_code, code)
);

CREATE TABLE academic_profiles (
    user_id        BIGINT      PRIMARY KEY REFERENCES users(id) ON DELETE CASCADE,
    career_code    VARCHAR(3)  NOT NULL,
    plan_code      VARCHAR(20) NOT NULL,
    history_loaded BOOLEAN     NOT NULL DEFAULT FALSE,
    FOREIGN KEY (career_code, plan_code)
        REFERENCES academic_plans (career_code, code)
);

-- Cursada actual/terminada de cada materia por usuario.
CREATE TABLE academic_subject_courses (
    user_id      BIGINT      NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    career_code  VARCHAR(3)  NOT NULL,
    plan_code    VARCHAR(20) NOT NULL,
    subject_code VARCHAR(20) NOT NULL,
    state        VARCHAR(16) NOT NULL CHECK (state IN ('IN_PROGRESS', 'COMPLETED')),
    grade        SMALLINT    CHECK (grade BETWEEN 1 AND 10),
    completed_on DATE,
    PRIMARY KEY (user_id, career_code, plan_code, subject_code),
    FOREIGN KEY (career_code, plan_code, subject_code)
        REFERENCES academic_subjects (career_code, plan_code, code),
    CHECK (state = 'COMPLETED' OR (grade IS NULL AND completed_on IS NULL))
);

-- Recursadas históricas, conservadas aunque la materia esté aprobada.
CREATE TABLE academic_subject_retakes (
    user_id      BIGINT      NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    career_code  VARCHAR(3)  NOT NULL,
    plan_code    VARCHAR(20) NOT NULL,
    subject_code VARCHAR(20) NOT NULL,
    PRIMARY KEY (user_id, career_code, plan_code, subject_code),
    FOREIGN KEY (career_code, plan_code, subject_code)
        REFERENCES academic_subjects (career_code, plan_code, code)
);


-- ============================================================================
-- Oferta académica: períodos, comisiones y horarios
-- (las materias viven en academic_subjects; los planes en academic_plans)
-- ============================================================================

CREATE TABLE academic_periods (
    id         BIGSERIAL PRIMARY KEY,
    year       INTEGER NOT NULL,
    semester   INTEGER NOT NULL,
    start_date DATE    NOT NULL,
    end_date   DATE    NOT NULL,
    UNIQUE (year, semester)
);

CREATE TABLE course_sections (
    id                 BIGSERIAL    PRIMARY KEY,
    subject_id         BIGINT       NOT NULL REFERENCES academic_subjects(id),
    academic_period_id BIGINT       NOT NULL REFERENCES academic_periods(id),
    course_code        VARCHAR(30)  NOT NULL,
    capacity           INTEGER,                -- NULL = cupo desconocido
    campus             VARCHAR(20)  NOT NULL,
    modality           VARCHAR(30)  NOT NULL,
    CONSTRAINT course_sections_subject_period_code_key
        UNIQUE (subject_id, academic_period_id, course_code)
);

CREATE INDEX idx_course_sections_period ON course_sections (academic_period_id);

CREATE TABLE section_professors (
    section_id BIGINT       NOT NULL REFERENCES course_sections(id) ON DELETE CASCADE,
    professor  VARCHAR(150) NOT NULL,
    PRIMARY KEY (section_id, professor)
);

CREATE TABLE section_schedules (
    id         BIGSERIAL    PRIMARY KEY,
    section_id BIGINT       NOT NULL REFERENCES course_sections(id) ON DELETE CASCADE,
    day_of_week VARCHAR(16) NOT NULL,
    start_time TIME         NOT NULL,
    end_time   TIME         NOT NULL,
    class_type VARCHAR(30)  NOT NULL
);

CREATE INDEX idx_section_schedules_section ON section_schedules (section_id);


-- ============================================================================
-- Intercambio de comisiones 1x1
-- ============================================================================

CREATE TABLE exchange_requests (
    id                 BIGSERIAL    PRIMARY KEY,
    user_id            BIGINT       NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    subject_id         BIGINT       NOT NULL REFERENCES academic_subjects(id) ON DELETE CASCADE,
    academic_period_id BIGINT       NOT NULL REFERENCES academic_periods(id) ON DELETE CASCADE,
    from_section_id    BIGINT       NOT NULL REFERENCES course_sections(id) ON DELETE CASCADE,
    to_section_id      BIGINT       NOT NULL REFERENCES course_sections(id) ON DELETE CASCADE,
    status             VARCHAR(20)  NOT NULL CHECK (status IN (
                           'PENDING', 'MATCHED', 'ACCEPTED', 'REJECTED', 'CANCELLED')),
    accepted_at        TIMESTAMPTZ,
    created_at         TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT exchange_requests_different_sections
        CHECK (from_section_id <> to_section_id)
);

-- Una sola publicación activa por usuario/materia/período; los estados
-- REJECTED y CANCELLED no bloquean volver a publicar.
CREATE UNIQUE INDEX uq_exchange_active_request
    ON exchange_requests (user_id, subject_id, academic_period_id)
    WHERE status IN ('PENDING', 'MATCHED', 'ACCEPTED');

-- findByUser_IdOrderByCreatedAtDesc
CREATE INDEX idx_exchange_user ON exchange_requests (user_id);

-- findInverse: buscar la publicación inversa de la misma materia/período
CREATE INDEX idx_exchange_inverse_lookup
    ON exchange_requests (subject_id, academic_period_id, status,
                          from_section_id, to_section_id);

CREATE TABLE exchange_matches (
    id           BIGSERIAL    PRIMARY KEY,
    request_a_id BIGINT       NOT NULL UNIQUE REFERENCES exchange_requests(id) ON DELETE CASCADE,
    request_b_id BIGINT       NOT NULL UNIQUE REFERENCES exchange_requests(id) ON DELETE CASCADE,
    created_at   TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT exchange_matches_order CHECK (request_a_id < request_b_id)
);
-- Forum academic subjects canonical
CREATE TABLE forum_subjects (
    code VARCHAR(20) PRIMARY KEY,
    name VARCHAR(160) NOT NULL
);

-- Mapping from catalog subject code to forum subject
CREATE TABLE forum_subject_codes (
    code VARCHAR(20) PRIMARY KEY,
    forum_subject_code VARCHAR(20) NOT NULL REFERENCES forum_subjects(code) ON DELETE CASCADE
);

CREATE INDEX idx_forum_subject_codes_forum_subject_code ON forum_subject_codes (forum_subject_code);

-- Professorships per forum subject
CREATE TABLE professorships (
    id BIGSERIAL PRIMARY KEY,
    subject_code VARCHAR(20) NOT NULL REFERENCES forum_subjects(code) ON DELETE CASCADE,
    name VARCHAR(120) NOT NULL,
    UNIQUE (subject_code, name),
    UNIQUE (id, subject_code)
);

CREATE INDEX idx_professorships_subject_code ON professorships (subject_code);

-- Professors per professorship (name only)
CREATE TABLE professorship_professors (
    professorship_id BIGINT NOT NULL REFERENCES professorships(id) ON DELETE CASCADE,
    professor_name VARCHAR(150) NOT NULL,
    PRIMARY KEY (professorship_id, professor_name)
);

-- Topics per forum subject
CREATE TABLE topics (
    id BIGSERIAL PRIMARY KEY,
    subject_code VARCHAR(20) NOT NULL REFERENCES forum_subjects(code) ON DELETE CASCADE,
    name VARCHAR(120) NOT NULL,
    position INT NOT NULL DEFAULT 0,
    UNIQUE (subject_code, name),
    UNIQUE (id, subject_code)
);

CREATE INDEX idx_topics_subject_code ON topics (subject_code);

-- Posts
CREATE TABLE posts (
    id BIGSERIAL PRIMARY KEY,
    author_id BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    type VARCHAR(10) NOT NULL,
    subject_code VARCHAR(20) NOT NULL,
    professorship_id BIGINT NULL,
    topic_id BIGINT NOT NULL,
    title VARCHAR(200) NOT NULL,
    body TEXT NOT NULL,
    material_kind VARCHAR(20) NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    FOREIGN KEY (professorship_id, subject_code) REFERENCES professorships(id, subject_code),
    FOREIGN KEY (topic_id, subject_code) REFERENCES topics(id, subject_code),
    CHECK (type IN ('QUESTION','MATERIAL')),
    CHECK (type <> 'QUESTION' OR (professorship_id IS NOT NULL AND material_kind IS NULL)),
    CHECK (type <> 'MATERIAL' OR material_kind IN ('APUNTE','EJERCICIO_RESUELTO','RESUMEN','EXAMEN_RESUELTO','OTRO')),
    CHECK (btrim(title) <> ''),
    CHECK (btrim(body) <> '' AND char_length(body) <= 4000)
);

CREATE INDEX idx_posts_author_id ON posts (author_id);
CREATE INDEX idx_posts_subject_prof_topic_created ON posts (subject_code, professorship_id, topic_id, created_at DESC);
CREATE INDEX idx_posts_subject_topic_type_created ON posts (subject_code, topic_id, type, created_at DESC);

-- Links for material posts
CREATE TABLE post_links (
    id BIGSERIAL PRIMARY KEY,
    post_id BIGINT NOT NULL REFERENCES posts(id) ON DELETE CASCADE,
    url VARCHAR(2048) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CHECK (url ~* '^https?://')
);

CREATE INDEX idx_post_links_post_id ON post_links (post_id);

-- Comments
CREATE TABLE comments (
    id BIGSERIAL PRIMARY KEY,
    post_id BIGINT NOT NULL REFERENCES posts(id) ON DELETE CASCADE,
    author_id BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    body TEXT NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CHECK (btrim(body) <> '' AND char_length(body) <= 2000)
);

CREATE INDEX idx_comments_post_id_created ON comments (post_id, created_at);
CREATE INDEX idx_comments_author_id ON comments (author_id);

-- Material ratings (useful votes)
CREATE TABLE material_ratings (
    post_id BIGINT NOT NULL REFERENCES posts(id) ON DELETE CASCADE,
    user_id BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (post_id, user_id)
);

CREATE INDEX idx_material_ratings_user_id ON material_ratings (user_id);

-- Notifications for post comments
CREATE TABLE notifications (
    id BIGSERIAL PRIMARY KEY,
    user_id BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    type VARCHAR(30) NOT NULL,
    actor_id BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    post_id BIGINT NOT NULL REFERENCES posts(id) ON DELETE CASCADE,
    comment_id BIGINT NOT NULL REFERENCES comments(id) ON DELETE CASCADE,
    read_at TIMESTAMPTZ NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CHECK (type IN ('POST_COMMENTED'))
);

CREATE INDEX idx_notifications_user_created ON notifications (user_id, created_at DESC);
CREATE INDEX idx_notifications_user_unread ON notifications (user_id) WHERE read_at IS NULL;
CREATE INDEX idx_notifications_actor_id ON notifications (actor_id);
CREATE INDEX idx_notifications_post_id ON notifications (post_id);
CREATE INDEX idx_notifications_comment_id ON notifications (comment_id);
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
ALTER TABLE material_ratings
    ADD COLUMN vote_type VARCHAR(10) NOT NULL DEFAULT 'LIKE';

ALTER TABLE material_ratings
    ADD CONSTRAINT material_ratings_vote_type_check
    CHECK (vote_type IN ('LIKE', 'DISLIKE'));
ALTER TABLE material_ratings
    ADD COLUMN IF NOT EXISTS vote_type VARCHAR(10) NOT NULL DEFAULT 'LIKE';

DO $$
BEGIN
    IF NOT EXISTS (
        SELECT 1
        FROM pg_constraint
        WHERE conname = 'material_ratings_vote_type_check'
    ) THEN
        ALTER TABLE material_ratings
            ADD CONSTRAINT material_ratings_vote_type_check
            CHECK (vote_type IN ('LIKE', 'DISLIKE'));
    END IF;
END $$;
INSERT INTO topics (subject_code, name, position)
SELECT fs.code, 'General', 0
FROM forum_subjects fs
WHERE NOT EXISTS (
    SELECT 1
    FROM topics t
    WHERE t.subject_code = fs.code
      AND t.name = 'General'
);
ALTER TABLE post_links DROP CONSTRAINT IF EXISTS post_links_url_check;

CREATE TABLE comment_ratings (
    comment_id BIGINT NOT NULL REFERENCES comments(id) ON DELETE CASCADE,
    user_id BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    vote_type VARCHAR(10) NOT NULL CHECK (vote_type IN ('LIKE', 'DISLIKE')),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (comment_id, user_id)
);

CREATE INDEX idx_comment_ratings_user_id ON comment_ratings (user_id);
CREATE TABLE section_reviews (
    id BIGSERIAL PRIMARY KEY,
    section_id BIGINT NOT NULL REFERENCES course_sections(id),
    author_id BIGINT REFERENCES users(id) ON DELETE SET NULL,
    rating SMALLINT NOT NULL CHECK (rating BETWEEN 1 AND 5),
    explanations SMALLINT CHECK (explanations BETWEEN 1 AND 5),
    workload SMALLINT CHECK (workload BETWEEN 1 AND 5),
    material SMALLINT CHECK (material BETWEEN 1 AND 5),
    organization SMALLINT CHECK (organization BETWEEN 1 AND 5),
    comment TEXT CHECK (length(comment) <= 3000),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    UNIQUE (section_id, author_id)
);
CREATE INDEX idx_section_reviews_section_date ON section_reviews (section_id, created_at DESC, id DESC);
CREATE INDEX idx_section_reviews_author ON section_reviews (author_id);
CREATE INDEX idx_sections_subject_course ON course_sections (subject_id, course_code, academic_period_id);
-- ============================================================================
-- V8__seed_forum_dummy_data.sql
-- Poblado de datos dummy realistas para Foros Académicos (FIUBAConnect):
--   * 18 usuarios principales con perfil completo (personal_data) + votantes
--   * Materias canónicas del foro (forum_subjects) y mapeo (forum_subject_codes)
--   * Foros generales y cátedras (professorships + professorship_professors)
--   * Temas por materia (topics)
--   * 20 publicaciones (posts + post_links) con sus comentarios (comments),
--     votos (material_ratings, comment_ratings) y notificaciones (notifications)
-- ============================================================================

-- ----------------------------------------------------------------------------
-- 1. Usuarios principales (U1..U18) y usuarios votantes auxiliares
-- ----------------------------------------------------------------------------
INSERT INTO users (google_id, onboarding_completed, created_at, updated_at) VALUES
    ('seed-u1-tszejnfeld', true, now() - interval '30 days', now() - interval '30 days'),
    ('seed-u2-vcorrea',    true, now() - interval '30 days', now() - interval '30 days'),
    ('seed-u3-mcapon',     true, now() - interval '30 days', now() - interval '30 days'),
    ('seed-u4-jponti',     true, now() - interval '30 days', now() - interval '30 days'),
    ('seed-u5-lrial',      true, now() - interval '30 days', now() - interval '30 days'),
    ('seed-u6-sklinger',   true, now() - interval '30 days', now() - interval '30 days'),
    ('seed-u7-fbarreneche',true, now() - interval '30 days', now() - interval '30 days'),
    ('seed-u8-czaccaria',  true, now() - interval '30 days', now() - interval '30 days'),
    ('seed-u9-bmerlo',     true, now() - interval '30 days', now() - interval '30 days'),
    ('seed-u10-mllasat',   true, now() - interval '30 days', now() - interval '30 days'),
    ('seed-u11-nzulaica',  true, now() - interval '30 days', now() - interval '30 days'),
    ('seed-u12-rblazquez', true, now() - interval '30 days', now() - interval '30 days'),
    ('seed-u13-jmendana',  true, now() - interval '30 days', now() - interval '30 days'),
    ('seed-u14-surbano',   true, now() - interval '30 days', now() - interval '30 days'),
    ('seed-u15-lciapponi', true, now() - interval '30 days', now() - interval '30 days'),
    ('seed-u16-adiazm',    true, now() - interval '30 days', now() - interval '30 days'),
    ('seed-u17-rberruezo', true, now() - interval '30 days', now() - interval '30 days'),
    ('seed-u18-pgaddi',    true, now() - interval '30 days', now() - interval '30 days')
ON CONFLICT (google_id) DO NOTHING;

-- Votantes adicionales para alcanzar hasta 52 votos reales por post/comentario
INSERT INTO users (google_id, onboarding_completed, created_at, updated_at)
SELECT 'seed-voter-' || g, true, now() - interval '25 days', now() - interval '25 days'
FROM generate_series(1, 40) AS g
ON CONFLICT (google_id) DO NOTHING;

INSERT INTO personal_data (user_id, institutional_email, padron, first_name, last_name, career_code, bio)
SELECT u.id, v.email, v.padron, v.first_name, v.last_name, v.career_code, v.bio
FROM (VALUES
    ('seed-u1-tszejnfeld',  'tszejnfeld@fi.uba.ar',  '110452', 'Tomás',     'Szejnfeld',   '036', 'Cursando 3er año de Informática en Paseo Colón.'),
    ('seed-u2-vcorrea',     'vcorrea@fi.uba.ar',     '108914', 'Valentina', 'Correa',      '036', 'Ayudante de 2da en Algoritmos. Fan de C y Python.'),
    ('seed-u3-mcapon',      'mcapon@fi.uba.ar',      '111203', 'Mateo',     'Capon',       '026', 'Estudiante de Ingeniería Mecánica. Simulaciones y fluidos.'),
    ('seed-u4-jponti',      'jponti@fi.uba.ar',      '109778', 'Julieta',   'Ponti',       '036', 'Informática FIUBA. Paso todos mis resúmenes a LaTeX.'),
    ('seed-u5-lrial',       'lrial@fi.uba.ar',       '107631', 'Lucas',     'Rial',        '025', 'Ingeniería Industrial. Coleccionista de parciales viejos.'),
    ('seed-u6-sklinger',    'sklinger@fi.uba.ar',    '112089', 'Sofía',     'Klinger',     '020', 'Ingeniería Civil orientación Hidráulica.'),
    ('seed-u7-fbarreneche', 'fbarreneche@fi.uba.ar', '106540', 'Franco',    'Barreneche',  '023', 'Ingeniería Electrónica. Procesamiento de señales y bajo nivel.'),
    ('seed-u8-czaccaria',   'czaccaria@fi.uba.ar',   '110890', 'Camila',    'Zaccaria',    '018', 'Lic. en Análisis de Sistemas.'),
    ('seed-u9-bmerlo',      'bmerlo@fi.uba.ar',      '112540', 'Bautista',  'Merlo',       '036', 'Recién arrancando la carrera después del CBC.'),
    ('seed-u10-mllasat',    'mllasat@fi.uba.ar',     '108312', 'Martina',   'Llasat',      '028', 'Ingeniería Química.'),
    ('seed-u11-nzulaica',   'nzulaica@fi.uba.ar',    '109105', 'Nicolás',   'Zulaica',     '036', 'Linux, C, Rust y Sistemas Operativos.'),
    ('seed-u12-rblazquez',  'rblazquez@fi.uba.ar',   '111780', 'Rocío',     'Blázquez',    '025', 'Estudiante de Ingeniería Industrial.'),
    ('seed-u13-jmendana',   'jmendana@fi.uba.ar',    '110119', 'Joaquín',   'Mendaña',     '022', 'Ingeniería Electricista.'),
    ('seed-u14-surbano',    'surbano@fi.uba.ar',     '109550', 'Sol',       'Urbano',      '036', 'Ingeniería en Informática. Ayudante ad-honorem.'),
    ('seed-u15-lciapponi',  'lciapponi@fi.uba.ar',   '107990', 'Lautaro',   'Ciapponi',    '026', 'Ingeniería Mecánica.'),
    ('seed-u16-adiazm',     'adiazm@fi.uba.ar',      '111402', 'Abril',     'Díaz Míguez', '090', 'Bioingeniería FIUBA.'),
    ('seed-u17-rberruezo',  'rberruezo@fi.uba.ar',   '108670', 'Ramiro',    'Berruezo',    '023', 'Ingeniería Electrónica. Fan de RISC-V y Arquitecturas.'),
    ('seed-u18-pgaddi',     'pgaddi@fi.uba.ar',      '110633', 'Pilar',     'Gaddi',       '036', 'Ingeniería en Informática.')
) AS v(google_id, email, padron, first_name, last_name, career_code, bio)
JOIN users u ON u.google_id = v.google_id
ON CONFLICT (user_id) DO NOTHING;

-- ----------------------------------------------------------------------------
-- 2. Materias canónicas del foro (forum_subjects) y equivalencias de códigos
-- ----------------------------------------------------------------------------
INSERT INTO forum_subjects (code, name) VALUES
    ('CB001', 'Análisis Matemático II'),
    ('CB002', 'Álgebra Lineal'),
    ('CB003', 'Probabilidad y Estadística'),
    ('CB005', 'Análisis Matemático III'),
    ('CB024', 'Física para Informática'),
    ('CB051', 'Modelación Numérica'),
    ('CB100', 'Algoritmos y Estructuras de Datos'),
    ('TB021', 'Fundamentos de Programación'),
    ('TB023', 'Organización del Computador'),
    ('TB025', 'Paradigmas de Programación'),
    ('TB026', 'Programación Concurrente'),
    ('TA043', 'Sistemas Operativos'),
    ('TA044', 'Base de Datos'),
    ('TA046', 'Ingeniería de Software I'),
    ('TA047', 'Ciencia de Datos'),
    ('TA048', 'Redes'),
    ('TC017', 'Gestión del Desarrollo de Sistemas Informáticos')
ON CONFLICT (code) DO NOTHING;

INSERT INTO forum_subject_codes (code, forum_subject_code) VALUES
    ('CB001', 'CB001'), ('61.03', 'CB001'), ('81.01', 'CB001'),
    ('CB002', 'CB002'), ('61.08', 'CB002'), ('81.02', 'CB002'),
    ('CB003', 'CB003'), ('61.09', 'CB003'), ('81.04', 'CB003'),
    ('CB005', 'CB005'), ('61.10', 'CB005'), ('81.05', 'CB005'),
    ('CB024', 'CB024'), ('62.01', 'CB024'), ('82.01', 'CB024'),
    ('CB051', 'CB051'), ('75.12', 'CB051'), ('95.04', 'CB051'), ('67.18', 'CB051'),
    ('CB100', 'CB100'), ('75.41', 'CB100'), ('95.15', 'CB100'),
    ('TB021', 'TB021'), ('75.40', 'TB021'), ('95.14', 'TB021'),
    ('TB023', 'TB023'), ('75.03', 'TB023'), ('66.70', 'TB023'),
    ('TB025', 'TB025'), ('75.07', 'TB025'), ('95.07', 'TB025'),
    ('TB026', 'TB026'), ('75.59', 'TB026'),
    ('TA043', 'TA043'), ('75.08', 'TA043'),
    ('TA044', 'TA044'), ('75.15', 'TA044'),
    ('TA046', 'TA046'), ('75.10', 'TA046'),
    ('TA047', 'TA047'), ('75.06', 'TA047'),
    ('TA048', 'TA048'), ('75.43', 'TA048'),
    ('TC017', 'TC017'), ('75.44', 'TC017')
ON CONFLICT (code) DO NOTHING;

-- ----------------------------------------------------------------------------
-- 3. Subforos por cátedra y Foros Generales (professorships + profesores)
-- ----------------------------------------------------------------------------
INSERT INTO professorships (subject_code, name) VALUES
    -- Foros Generales para materias homogéneas / multicátedra
    ('CB001', 'Foro General · Análisis Matemático II'),
    ('CB001', 'Cátedra Mancilla Aguilar'),
    ('CB002', 'Foro General · Álgebra Lineal'),
    ('CB002', 'Cátedra Vargas'),
    ('CB003', 'Foro General · Probabilidad y Estadística'),
    ('CB003', 'Cátedra Pérez'),
    ('CB005', 'Foro General · Análisis Matemático III'),
    ('TB021', 'Foro General · Fundamentos de Programación'),
    -- Subforos de cátedras específicas
    ('CB100', 'Cátedra Buchwald'),
    ('TA044', 'Cátedra Román'),
    ('TA043', 'Cátedra Méndez'),
    ('CB051', 'Cátedra Re / Otero'),
    ('TC017', 'Cátedra Fontela'),
    ('TB026', 'Cátedra Deymonnaz'),
    ('CB024', 'Cátedra Sorichetti'),
    ('TB023', 'Cátedra Volpi'),
    ('TB025', 'Cátedra Sánchez'),
    ('TA048', 'Cátedra Álvarez Hamelin'),
    ('TA046', 'Cátedra Villagra'),
    ('TA047', 'Cátedra Martinelli')
ON CONFLICT (subject_code, name) DO NOTHING;

INSERT INTO professorship_professors (professorship_id, professor_name)
SELECT p.id, v.prof_name
FROM (VALUES
    ('CB001', 'Foro General · Análisis Matemático II', 'Comunidad General FIUBA (Todas las cátedras)'),
    ('CB001', 'Cátedra Mancilla Aguilar', 'José Luis Mancilla Aguilar'),
    ('CB001', 'Cátedra Mancilla Aguilar', 'Julio Antonio Mendieta'),
    ('CB001', 'Cátedra Mancilla Aguilar', 'Hernán Diego Centeno'),
    ('CB002', 'Foro General · Álgebra Lineal', 'Comunidad General FIUBA (Vargas / López / Vibrentis)'),
    ('CB002', 'Cátedra Vargas', 'Gabriela Vargas'),
    ('CB002', 'Cátedra Vargas', 'Florencia Alejandra Torlasco'),
    ('CB003', 'Foro General · Probabilidad y Estadística', 'Comunidad General FIUBA (Pérez / Bello / Kornblit / Sosa)'),
    ('CB003', 'Cátedra Pérez', 'Silvia Noemí Pérez'),
    ('CB005', 'Foro General · Análisis Matemático III', 'Gustavo Marcelo Murmis'),
    ('CB005', 'Foro General · Análisis Matemático III', 'Graciela Adriana González'),
    ('TB021', 'Foro General · Fundamentos de Programación', 'Diego Essaya / Mariano Méndez / Pablo Guarna'),
    ('CB100', 'Cátedra Buchwald', 'Martín Ezequiel Buchwald'),
    ('CB100', 'Cátedra Buchwald', 'Federico Martín Esteban'),
    ('CB100', 'Cátedra Buchwald', 'Ezequiel David Genender Peña'),
    ('TA044', 'Cátedra Román', 'Lucas Alejandro Román'),
    ('TA044', 'Cátedra Román', 'Sebastián Campoamor'),
    ('TA043', 'Cátedra Méndez', 'Mariano Méndez'),
    ('TA043', 'Cátedra Méndez', 'Patricio Iribarne Catella'),
    ('CB051', 'Cátedra Re / Otero', 'Mariano Re'),
    ('CB051', 'Cátedra Re / Otero', 'Alejandro Daniel Otero'),
    ('TC017', 'Cátedra Fontela', 'Moisés Carlos Fontela'),
    ('TC017', 'Cátedra Fontela', 'Marcelo Hernán Schenone'),
    ('TB026', 'Cátedra Deymonnaz', 'Pablo Andrés Deymonnaz'),
    ('TB026', 'Cátedra Deymonnaz', 'Ariel Alejandro Scarpinelli'),
    ('CB024', 'Cátedra Sorichetti', 'Patricio Aníbal Sorichetti'),
    ('CB024', 'Cátedra Sorichetti', 'Claudia Leda Matteo'),
    ('TB023', 'Cátedra Volpi', 'Marcelo Eduardo Volpi'),
    ('TB023', 'Cátedra Volpi', 'Pedro Ignacio Martos'),
    ('TB025', 'Cátedra Sánchez', 'Diego Sánchez'),
    ('TB025', 'Cátedra Sánchez', 'José Pablo Suárez'),
    ('TA048', 'Cátedra Álvarez Hamelin', 'José Ignacio Álvarez Hamelin'),
    ('TA048', 'Cátedra Álvarez Hamelin', 'Juan Ignacio López Pécora'),
    ('TA046', 'Cátedra Villagra', 'Sergio Gustavo Villagra'),
    ('TA046', 'Cátedra Villagra', 'Diego Fernando Montaldo'),
    ('TA047', 'Cátedra Martinelli', 'Damián Ariel Martinelli'),
    ('TA047', 'Cátedra Martinelli', 'Natalia Golmar')
) AS v(subject_code, prof_group_name, prof_name)
JOIN professorships p ON p.subject_code = v.subject_code AND p.name = v.prof_group_name
ON CONFLICT (professorship_id, professor_name) DO NOTHING;

-- ----------------------------------------------------------------------------
-- 4. Temas por materia (topics)
-- ----------------------------------------------------------------------------
INSERT INTO topics (subject_code, name, position)
SELECT fs.code, 'General', 0
FROM forum_subjects fs
ON CONFLICT (subject_code, name) DO NOTHING;

INSERT INTO topics (subject_code, name, position) VALUES
    ('CB001', 'Integrales de Superficie y Teoremas Integrales', 1),
    ('CB001', 'Ecuaciones Diferenciales y Campos Conservativos', 2),
    ('CB001', 'Diferenciabilidad, Taylor y Extremos', 3),
    ('CB002', 'Transformaciones Lineales, Autovalores y SVD', 1),
    ('CB002', 'Autovalores, Autovectores y Diagonalización', 2),
    ('CB002', 'Subespacios y Producto Interno', 3),
    ('CB003', 'Vectores Aleatorios y Transformaciones', 1),
    ('CB003', 'TCL, Estimación y Cadenas de Markov', 2),
    ('CB003', 'Variables Aleatorias y Distribuciones', 3),
    ('CB005', 'Variable Compleja, Series de Laurent y Residuos', 1),
    ('CB024', 'Ecuaciones de Maxwell, Inducción y Ondas', 1),
    ('CB051', 'Diferencias Finitas, Navier-Stokes y Sistemas Ralos', 1),
    ('CB100', 'Punteros, Memoria Dinámica y Valgrind', 1),
    ('CB100', 'Árboles, Grafos y Complejidad', 2),
    ('TB023', 'Assembler RISC-V y Convención de Llamada', 1),
    ('TB025', 'Programación Funcional (Inmutabilidad, Map, Filter, Reduce)', 1),
    ('TB026', 'Modelos de Concurrencia en Rust', 1),
    ('TA043', 'Sincronización, Semáforos y Deadlocks', 1),
    ('TA046', 'Análisis Orientado a Objetos y UML', 1),
    ('TA047', 'Validación Cruzada, Feature Engineering y Modelos de Ensamble', 1),
    ('TA048', 'Capa de Transporte (TCP / UDP) y Ruteo IP', 1),
    ('TC017', 'Metodologías Ágiles', 1)
ON CONFLICT (subject_code, name) DO NOTHING;

-- ----------------------------------------------------------------------------
-- 5. Poblado de las 20 publicaciones, links, comentarios, votos y notificaciones
-- ----------------------------------------------------------------------------
DO $$
DECLARE
    u1  BIGINT; u2  BIGINT; u3  BIGINT; u4  BIGINT; u5  BIGINT; u6  BIGINT;
    u7  BIGINT; u8  BIGINT; u9  BIGINT; u10 BIGINT; u11 BIGINT; u12 BIGINT;
    u13 BIGINT; u14 BIGINT; u15 BIGINT; u16 BIGINT; u17 BIGINT; u18 BIGINT;

    p_id BIGINT;
    c_id BIGINT;
BEGIN
    SELECT id INTO u1  FROM users WHERE google_id = 'seed-u1-tszejnfeld';
    SELECT id INTO u2  FROM users WHERE google_id = 'seed-u2-vcorrea';
    SELECT id INTO u3  FROM users WHERE google_id = 'seed-u3-mcapon';
    SELECT id INTO u4  FROM users WHERE google_id = 'seed-u4-jponti';
    SELECT id INTO u5  FROM users WHERE google_id = 'seed-u5-lrial';
    SELECT id INTO u6  FROM users WHERE google_id = 'seed-u6-sklinger';
    SELECT id INTO u7  FROM users WHERE google_id = 'seed-u7-fbarreneche';
    SELECT id INTO u8  FROM users WHERE google_id = 'seed-u8-czaccaria';
    SELECT id INTO u9  FROM users WHERE google_id = 'seed-u9-bmerlo';
    SELECT id INTO u10 FROM users WHERE google_id = 'seed-u10-mllasat';
    SELECT id INTO u11 FROM users WHERE google_id = 'seed-u11-nzulaica';
    SELECT id INTO u12 FROM users WHERE google_id = 'seed-u12-rblazquez';
    SELECT id INTO u13 FROM users WHERE google_id = 'seed-u13-jmendana';
    SELECT id INTO u14 FROM users WHERE google_id = 'seed-u14-surbano';
    SELECT id INTO u15 FROM users WHERE google_id = 'seed-u15-lciapponi';
    SELECT id INTO u16 FROM users WHERE google_id = 'seed-u16-adiazm';
    SELECT id INTO u17 FROM users WHERE google_id = 'seed-u17-rberruezo';
    SELECT id INTO u18 FROM users WHERE google_id = 'seed-u18-pgaddi';

    -- Evitar duplicación si la migración se re-ejecutara manualmente
    IF EXISTS (SELECT 1 FROM posts WHERE title = 'duda con gauss cuando la superficie no es cerrada (ej de final)') THEN
        RETURN;
    END IF;

    -- ========================================================================
    -- EJEMPLO 1: Análisis Matemático II (Foro General) - Gauss con tapa
    -- ========================================================================
    INSERT INTO posts (author_id, type, subject_code, professorship_id, topic_id, title, body, material_kind, created_at)
    VALUES (
        u1, 'QUESTION', 'CB001',
        (SELECT id FROM professorships WHERE subject_code = 'CB001' AND name = 'Foro General · Análisis Matemático II'),
        (SELECT id FROM topics WHERE subject_code = 'CB001' AND name = 'Integrales de Superficie y Teoremas Integrales'),
        'duda con gauss cuando la superficie no es cerrada (ej de final)',
        E'buenas, estoy haciendo un final viejo y en el punto 3 piden calcular el flujo de F(x,y,z) = (x^3 + sen(yz), y^3 - e^x, 3z - x^2*z - y^2*z) a traves del paraboloide z = 4 - x^2 - y^2 con z >= 0 orientado hacia arriba.\n\ncomo es abierto quise ir por stokes o parametrizar directo pero me queda ese sen(yz) y el e^x que son incalculables. se puede mandar gauss igual poniendole una tapa en z=0?? me confunde para donde tiene que apuntar la normal de la tapa cuando despejo',
        NULL, now() - interval '3 days'
    ) RETURNING id INTO p_id;

    INSERT INTO material_ratings (post_id, user_id, vote_type)
    SELECT p_id, id, 'LIKE' FROM users WHERE id <> u1 ORDER BY id LIMIT 28;
    INSERT INTO material_ratings (post_id, user_id, vote_type)
    SELECT p_id, id, 'DISLIKE' FROM users WHERE id <> u1 AND id NOT IN (SELECT user_id FROM material_ratings WHERE post_id = p_id) ORDER BY id LIMIT 1;

    -- Comentario 1.1 (Valentina - Más votada)
    INSERT INTO comments (post_id, author_id, body, created_at) VALUES (
        p_id, u2,
        E'sii obvio, siempre que veas un sen(yz) en P o cosas asi raras que no dependen de la variable de esa componente es fija que tenes que usar divergencia porque al derivar se vuelan.\nfijate que div(F) = 3x^2 + 3y^2 + 3 - x^2 - y^2 = 2(x^2 + y^2) + 3, queda re linda.\n\ncomo gauss pide superficie cerrada te armas S_cerrada = S U Tapa (el circulo x^2+y^2 <= 4 en z=0).\npara que las normales sean todas SALIENTES al volumen: la del paraboloide hacia arriba ya sale, pero la de la tapa en z=0 tiene que apuntar para abajo, o sea n = (0, 0, -1).\nentonces: Flujo(S) + Flujo(Tapa) = integral triple de div(F).\nencima si reemplazas z=0 en la 3ra componente de F te da 0, asi que el flujo en la tapa da 0 jajaja ni lo tenes que integrar. pasas la triple a cilindricas y sale al toque',
        now() - interval '3 days' + interval '25 minutes'
    ) RETURNING id INTO c_id;
    INSERT INTO comment_ratings (comment_id, user_id, vote_type) SELECT c_id, id, 'LIKE' FROM users WHERE id <> u2 ORDER BY id LIMIT 34;
    INSERT INTO notifications (user_id, type, actor_id, post_id, comment_id, created_at) VALUES (u1, 'POST_COMMENTED', u2, p_id, c_id, now() - interval '3 days' + interval '25 minutes');

    -- Comentario 1.2 (Lautaro)
    INSERT INTO comments (post_id, author_id, body, created_at) VALUES (
        p_id, u15,
        'ojo que si rendis en catedra mancilla o zitto aclara si o si antes de plantear gauss que F es C1 en todo R3 y que la superficie cerrada encierra un volumen simple. si no pones las hipotesis te bajan medio punto aunque el numero te de bien, son re pesados con eso',
        now() - interval '2 days' - interval '4 hours'
    ) RETURNING id INTO c_id;
    INSERT INTO comment_ratings (comment_id, user_id, vote_type) SELECT c_id, id, 'LIKE' FROM users WHERE id <> u15 ORDER BY id LIMIT 11;
    INSERT INTO notifications (user_id, type, actor_id, post_id, comment_id, created_at) VALUES (u1, 'POST_COMMENTED', u15, p_id, c_id, now() - interval '2 days' - interval '4 hours');

    -- Comentario 1.3 (Lucas - con dislikes)
    INSERT INTO comments (post_id, author_id, body, created_at) VALUES (
        p_id, u5,
        'por stokes sale tambien eh, tomas el borde que es la circunferencia en z=0 y listo',
        now() - interval '2 days' - interval '2 hours'
    ) RETURNING id INTO c_id;
    INSERT INTO comment_ratings (comment_id, user_id, vote_type) SELECT c_id, id, 'DISLIKE' FROM users WHERE id <> u5 ORDER BY id LIMIT 5;

    -- Comentario 1.4 (Franco)
    INSERT INTO comments (post_id, author_id, body, created_at) VALUES (
        p_id, u7,
        '@Lucas no podes usar stokes aca porque te piden el flujo de F, no del rotor de F... tendrias que buscar un potencial vectorial de F que es un parto',
        now() - interval '2 days' - interval '1 hour'
    ) RETURNING id INTO c_id;
    INSERT INTO comment_ratings (comment_id, user_id, vote_type) SELECT c_id, id, 'LIKE' FROM users WHERE id <> u7 ORDER BY id LIMIT 9;

    -- Comentario 1.5 (Tomás - Autor)
    INSERT INTO comments (post_id, author_id, body, created_at) VALUES (
        p_id, u1,
        'uh no habia visto que en z=0 se anulaba la tercera componente de F, que ciego. ahi me dio 48 pi, gracias valen y lauta!!',
        now() - interval '2 days'
    ) RETURNING id INTO c_id;
    INSERT INTO comment_ratings (comment_id, user_id, vote_type) SELECT c_id, id, 'LIKE' FROM users WHERE id <> u1 ORDER BY id LIMIT 4;

    -- ========================================================================
    -- EJEMPLO 2: Álgebra Lineal (Foro General) - Resumen 2do parcial y SVD
    -- ========================================================================
    INSERT INTO posts (author_id, type, subject_code, professorship_id, topic_id, title, body, material_kind, created_at)
    VALUES (
        u4, 'MATERIAL', 'CB002',
        (SELECT id FROM professorships WHERE subject_code = 'CB002' AND name = 'Foro General · Álgebra Lineal'),
        (SELECT id FROM topics WHERE subject_code = 'CB002' AND name = 'Transformaciones Lineales, Autovalores y SVD'),
        'Resumen completo 2do parcial y coloquio (TL, autovalores, subespacios, SVD)',
        E'holaa, les paso el pdf con el resumen que arme cuando la curse el cuatri pasado y le agregue un par de cosas de SVD y minimos cuadrados que estuve viendo para el final.\nsirve para todas las catedras (vargas, lopez, vibrentis) porque la guia es la misma. al final del pdf puse una hoja tipo machete con el paso a paso para armar las matrices U, Sigma y V de valores singulares sin pifiarle a los signos de los autovectores que siempre marea. exitos a los que rinden esta semana!',
        'RESUMEN', now() - interval '5 days'
    ) RETURNING id INTO p_id;

    INSERT INTO post_links (post_id, url) VALUES
        (p_id, 'https://drive.google.com/file/d/1fiuBaAlg2ResumenSVD2026/view'),
        (p_id, 'https://github.com/jponti-fiuba/apuntes-algebra-lineal-latex');

    INSERT INTO material_ratings (post_id, user_id, vote_type)
    SELECT p_id, id, 'LIKE' FROM users WHERE id <> u4 ORDER BY id LIMIT 52;

    INSERT INTO comments (post_id, author_id, body, created_at) VALUES (
        p_id, u6,
        'te amo juli, la hoja 7 explicando como completar la base ortonormal de U cuando te da un valor singular 0 me acaba de salvar el cuatrimestre literal',
        now() - interval '4 days'
    ) RETURNING id INTO c_id;
    INSERT INTO comment_ratings (comment_id, user_id, vote_type) SELECT c_id, id, 'LIKE' FROM users WHERE id <> u6 ORDER BY id LIMIT 14;
    INSERT INTO notifications (user_id, type, actor_id, post_id, comment_id, created_at) VALUES (u4, 'POST_COMMENTED', u6, p_id, c_id, now() - interval '4 days');

    INSERT INTO comments (post_id, author_id, body, created_at) VALUES (
        p_id, u7,
        'muy bueno che. un detalle nomas en la pag 4 donde dice matrices semejantes pusiste que tienen los mismos autovectores y en realidad tienen mismos autovalores y polinomio caracteristico, los autovectores cambian con P. todo el resto impecable',
        now() - interval '3 days'
    ) RETURNING id INTO c_id;
    INSERT INTO comment_ratings (comment_id, user_id, vote_type) SELECT c_id, id, 'LIKE' FROM users WHERE id <> u7 ORDER BY id LIMIT 7;
    INSERT INTO notifications (user_id, type, actor_id, post_id, comment_id, created_at) VALUES (u4, 'POST_COMMENTED', u7, p_id, c_id, now() - interval '3 days');

    INSERT INTO comments (post_id, author_id, body, created_at) VALUES (
        p_id, u9,
        'alguno sabe si en el parcial de vargas toman demostraciones de SVD o es todo practica con numeros?',
        now() - interval '2 days'
    ) RETURNING id INTO c_id;
    INSERT INTO comment_ratings (comment_id, user_id, vote_type) SELECT c_id, id, 'LIKE' FROM users WHERE id <> u9 ORDER BY id LIMIT 2;

    -- ========================================================================
    -- EJEMPLO 3: Algoritmos (Cátedra Buchwald) - Valgrind Invalid read en Hash
    -- ========================================================================
    INSERT INTO posts (author_id, type, subject_code, professorship_id, topic_id, title, body, material_kind, created_at)
    VALUES (
        u8, 'QUESTION', 'CB100',
        (SELECT id FROM professorships WHERE subject_code = 'CB100' AND name = 'Cátedra Buchwald'),
        (SELECT id FROM topics WHERE subject_code = 'CB100' AND name = 'Punteros, Memoria Dinámica y Valgrind'),
        'valgrind me tira Invalid read of size 8 en hash_destruir y no entiendo por que',
        E'gente estoy hace 3 horas con esto y me estoy volviendo loca. me pasan todas las pruebas locales del hash abierto menos las de volumen con valgrind porque me salta Invalid read of size 8 adentro de hash_destruir.\n\npara borrar cada balde recorro la lista con un iterador externo, adentro del while hago free(par->clave), si hay destruir_dato hago destruir_dato(par->dato), despues free(par) y avanzo el iterador. cuando termina el while llamo a lista_destruir(tabla[i], NULL).\nsi le paso NULL a lista_destruir por que se queja valgrind??',
        NULL, now() - interval '1 day'
    ) RETURNING id INTO p_id;

    INSERT INTO material_ratings (post_id, user_id, vote_type)
    SELECT p_id, id, 'LIKE' FROM users WHERE id <> u8 ORDER BY id LIMIT 19;

    INSERT INTO comments (post_id, author_id, body, created_at) VALUES (
        p_id, u11,
        E'fijate dos cosas: primero, para que creas un iterador externo si vas a vaciar toda la lista? hace directamente while (!lista_esta_vacia(balde)) { par = lista_borrar_primero(balde); ... } y al final lista_destruir(balde, NULL), te ahorras allocar el iterador.\n\nsegundo, casi seguro que el invalid read no es culpa de hash_destruir sino de hash_guardar o de redimensionar. cuando reemplazas una clave que ya existia o cuando redimensionas la tabla, seguro hiciste free(par) de algun elemento pero dejaste el nodo vivo adentro de la lista apuntando a basura, entonces cuando llegas a hash_destruir queres hacer free(par->clave) de un par que ya liberaste antes.\ncorrelo con valgrind --track-origins=yes y mira abajo del Invalid read donde dice "Address 0x... is 0 bytes inside a block free''d at", ahi te dice la linea exacta donde hiciste el primer free',
        now() - interval '22 hours'
    ) RETURNING id INTO c_id;
    INSERT INTO comment_ratings (comment_id, user_id, vote_type) SELECT c_id, id, 'LIKE' FROM users WHERE id <> u11 ORDER BY id LIMIT 25;
    INSERT INTO notifications (user_id, type, actor_id, post_id, comment_id, created_at) VALUES (u8, 'POST_COMMENTED', u11, p_id, c_id, now() - interval '22 hours');

    INSERT INTO comments (post_id, author_id, body, created_at) VALUES (
        p_id, u1,
        'tal cual dice nico, a mi me paso ayer!! era en redimensionar, yo llamaba a hash_guardar en la tabla nueva y hacia free del par viejo pero nunca sacaba el nodo de la lista vieja antes de destruirla',
        now() - interval '20 hours'
    ) RETURNING id INTO c_id;
    INSERT INTO comment_ratings (comment_id, user_id, vote_type) SELECT c_id, id, 'LIKE' FROM users WHERE id <> u1 ORDER BY id LIMIT 10;

    INSERT INTO comments (post_id, author_id, body, created_at) VALUES (
        p_id, u8,
        'ERA ESO LPM en hash_guardar cuando pisaba el dato de una clave repetida estaba liberando todo el struct par en vez de liberar solo el dato viejo. ya paso todo en verde en el corrector, mil gracias chicos!!',
        now() - interval '18 hours'
    ) RETURNING id INTO c_id;
    INSERT INTO comment_ratings (comment_id, user_id, vote_type) SELECT c_id, id, 'LIKE' FROM users WHERE id <> u8 ORDER BY id LIMIT 5;

    -- ========================================================================
    -- EJEMPLO 4: Probabilidad y Estadística (Foro General) - Triángulo U = Y/X
    -- ========================================================================
    INSERT INTO posts (author_id, type, subject_code, professorship_id, topic_id, title, body, material_kind, created_at)
    VALUES (
        u3, 'QUESTION', 'CB003',
        (SELECT id FROM professorships WHERE subject_code = 'CB003' AND name = 'Foro General · Probabilidad y Estadística'),
        (SELECT id FROM topics WHERE subject_code = 'CB003' AND name = 'Vectores Aleatorios y Transformaciones'),
        'duda con los limites de integracion en el ej del triangulo (guia 4)',
        E'buenas! en el ej de la guia donde (X,Y) es uniforme en el triangulo 0 < y < x < 1, o sea f(x,y) = 2 en ese recinto, piden la densidad de U = Y/X.\nhice el cambio U = Y/X, V = X, saque el jacobiano que me dio v, entonces f_UV(u,v) = 2v.\nmi duda es cuando integro v para sacar la marginal f_U(u): yo integre v entre 0 y 1 y me quedo f_U(u) = 1 entre 0 y 1, pero un amigo me dice que los limites de v dependen de u porque antes era un triangulo. a mi me cierra que de entre 0 y 1 porque la integral da 1, pero nose si fue de casualidad',
        NULL, now() - interval '4 days'
    ) RETURNING id INTO p_id;

    INSERT INTO material_ratings (post_id, user_id, vote_type)
    SELECT p_id, id, 'LIKE' FROM users WHERE id <> u3 ORDER BY id LIMIT 15;

    INSERT INTO comments (post_id, author_id, body, created_at) VALUES (
        p_id, u7,
        E'esta bien como lo hiciste vos! te quedan independientes U y V aunque X e Y no lo sean.\nmira, como x = v e y = u*v, reemplazas en las desigualdades originales 0 < y < x < 1:\n1) 0 < u*v -> como v > 0, te queda u > 0\n2) u*v < v -> dividis por v y te queda u < 1\n3) v < 1 (y como v = x > 0, tenes 0 < v < 1)\n\no sea el triangulo en (x,y) se transforma en el cuadrado (0,1) x (0,1) en el plano (u,v). a tu amigo seguro le quedaron cruzados los limites porque habra elegido V = Y en vez de V = X, que ahi si te queda v < u < 1 y es mas molesto',
        now() - interval '4 days' + interval '1 hour'
    ) RETURNING id INTO c_id;
    INSERT INTO comment_ratings (comment_id, user_id, vote_type) SELECT c_id, id, 'LIKE' FROM users WHERE id <> u7 ORDER BY id LIMIT 21;
    INSERT INTO notifications (user_id, type, actor_id, post_id, comment_id, created_at) VALUES (u3, 'POST_COMMENTED', u7, p_id, c_id, now() - interval '4 days' + interval '1 hour');

    INSERT INTO comments (post_id, author_id, body, created_at) VALUES (
        p_id, u5,
        'mas facil todavia para el parcial: cuando te piden una sola variable U = Y/X no hagas jacobiano con variable auxiliar, saca la acumulada F_U(u) = P(Y/X <= u) = P(Y <= u*X). dibujas la recta y = u*x adentro del triangulo, calculas el area del triangulito de abajo que es base*altura/2 = 1*u/2, multiplicas por la densidad conjunta que vale 2 y te da F_U(u) = u. derivas y listo, 30 segundos y no le erras nunca al recinto',
        now() - interval '3 days'
    ) RETURNING id INTO c_id;
    INSERT INTO comment_ratings (comment_id, user_id, vote_type) SELECT c_id, id, 'LIKE' FROM users WHERE id <> u5 ORDER BY id LIMIT 8;

    -- ========================================================================
    -- EJEMPLO 5: Base de Datos (Cátedra Román) - Fechas de parcialito y TP
    -- ========================================================================
    INSERT INTO posts (author_id, type, subject_code, professorship_id, topic_id, title, body, material_kind, created_at)
    VALUES (
        u5, 'QUESTION', 'TA044',
        (SELECT id FROM professorships WHERE subject_code = 'TA044' AND name = 'Cátedra Román'),
        (SELECT id FROM topics WHERE subject_code = 'TA044' AND name = 'General'),
        'fechas de parcialitos, grupos de tp y que onda la catedra roman?',
        E'Buenas, me aceptaron el cambio de comision recien ayer y todavia no me matricularon en el campus.\nalguno que haya ido la primera clase me tira la data de cuando son los parcialitos y de cuantos es el tp? y de paso los que ya la cursaron, que tan picante es el parcial comparando con las practicas? gracias!!',
        NULL, now() - interval '6 days'
    ) RETURNING id INTO p_id;

    INSERT INTO material_ratings (post_id, user_id, vote_type)
    SELECT p_id, id, 'LIKE' FROM users WHERE id <> u5 ORDER BY id LIMIT 22;
    INSERT INTO material_ratings (post_id, user_id, vote_type)
    SELECT p_id, id, 'DISLIKE' FROM users WHERE id <> u5 AND id NOT IN (SELECT user_id FROM material_ratings WHERE post_id = p_id) ORDER BY id LIMIT 1;

    INSERT INTO comments (post_id, author_id, body, created_at) VALUES (
        p_id, u4,
        E'holaa! mira en la primera clase dijeron esto:\n- el TP es de a 4 personas, usamos PostgreSQL. tiene dos entregas, la primera en la semana 6 (DER + pasaje a tablas) y la segunda en la semana 11 (triggers, stored procedures y transacciones).\n- en la semana 8 hay un parcialito practico de algebra relacional y SQL, y en la semana 13 es el parcial grande con toda la teoria (normalizacion, arboles B+, concurrencia, log).\nla catedra es un 10, seba en la practica explica recontra bien y los ejercicios que hace en el pizarron son calcados a los del parcial. practica mucho division en SQL con doble NOT EXISTS y funciones ventana que entra seguro',
        now() - interval '6 days' + interval '2 hours'
    ) RETURNING id INTO c_id;
    INSERT INTO comment_ratings (comment_id, user_id, vote_type) SELECT c_id, id, 'LIKE' FROM users WHERE id <> u4 ORDER BY id LIMIT 18;
    INSERT INTO notifications (user_id, type, actor_id, post_id, comment_id, created_at) VALUES (u5, 'POST_COMMENTED', u4, p_id, c_id, now() - interval '6 days' + interval '2 hours');

    INSERT INTO comments (post_id, author_id, body, created_at) VALUES (
        p_id, u8,
        'aprovecho el post: con una amiga somos 2 para el tp, si a vos lucas o a alguien mas le falta grupo avisen! mi mail es czaccaria@fi.uba.ar',
        now() - interval '5 days'
    ) RETURNING id INTO c_id;
    INSERT INTO comment_ratings (comment_id, user_id, vote_type) SELECT c_id, id, 'LIKE' FROM users WHERE id <> u8 ORDER BY id LIMIT 7;

    -- ========================================================================
    -- EJEMPLO 6: Análisis Matemático II (Cátedra Mancilla) - 6 parciales resueltos
    -- ========================================================================
    INSERT INTO posts (author_id, type, subject_code, professorship_id, topic_id, title, body, material_kind, created_at)
    VALUES (
        u15, 'MATERIAL', 'CB001',
        (SELECT id FROM professorships WHERE subject_code = 'CB001' AND name = 'Cátedra Mancilla Aguilar'),
        (SELECT id FROM topics WHERE subject_code = 'CB001' AND name = 'Ecuaciones Diferenciales y Campos Conservativos'),
        '6 primeros parciales resueltos paso a paso (mancilla / maulhardt)',
        E'buenas gente, subo una carpeta de drive con 6 primeros parciales que resolvi practicando para el parcial del cuatri pasado y los fui chequeando en consulta con mendieta y centeno.\nestan todos los clasicos que toman siempre en paseo colon: hallar funcion potencial acoplada con una EDO lineal para sacar h(y), plano tangente con cauchy-dini y multiplicadores de lagrange en interseccion de cilindro con plano. ojala les sirva!',
        'EJERCICIO_RESUELTO', now() - interval '7 days'
    ) RETURNING id INTO p_id;

    INSERT INTO post_links (post_id, url) VALUES
        (p_id, 'https://drive.google.com/drive/folders/1am2ParcialesMancillaResueltos');

    INSERT INTO material_ratings (post_id, user_id, vote_type)
    SELECT p_id, id, 'LIKE' FROM users WHERE id <> u15 ORDER BY id LIMIT 41;

    INSERT INTO comments (post_id, author_id, body, created_at) VALUES (
        p_id, u3,
        'sos gigante lauta. el del 1c 2025 punto 2 (el de hallar f(x) para que admita potencial en un recinto simplemente conexo) lo tomaron casi igual en el recu pasado cambiando un exponente nomas',
        now() - interval '5 days'
    ) RETURNING id INTO c_id;
    INSERT INTO comment_ratings (comment_id, user_id, vote_type) SELECT c_id, id, 'LIKE' FROM users WHERE id <> u3 ORDER BY id LIMIT 12;

    INSERT INTO comments (post_id, author_id, body, created_at) VALUES (
        p_id, u1,
        'che en el parcial 4 ej 1b cuando evaluas el gradiente de F en el (1, -1, 2) no te tendria que dar -3 en la derivada respecto de y?? creo que te comiste un menos al derivar x^2 * y^3, igual el planteo de dini se entiende perfecto',
        now() - interval '4 days' - interval '3 hours'
    ) RETURNING id INTO c_id;
    INSERT INTO comment_ratings (comment_id, user_id, vote_type) SELECT c_id, id, 'LIKE' FROM users WHERE id <> u1 ORDER BY id LIMIT 5;

    INSERT INTO comments (post_id, author_id, body, created_at) VALUES (
        p_id, u15,
        'uh tenes razon tomi, puse (-1)^2 = -1 como un campeon jajaja. ahi subi una nota al lado del pdf en el drive aclarandolo, gracias por avisar!',
        now() - interval '4 days'
    ) RETURNING id INTO c_id;
    INSERT INTO comment_ratings (comment_id, user_id, vote_type) SELECT c_id, id, 'LIKE' FROM users WHERE id <> u15 ORDER BY id LIMIT 6;

    -- ========================================================================
    -- EJEMPLO 7: Sistemas Operativos (Cátedra Méndez) - while vs if en cond_wait
    -- ========================================================================
    INSERT INTO posts (author_id, type, subject_code, professorship_id, topic_id, title, body, material_kind, created_at)
    VALUES (
        u1, 'QUESTION', 'TA043',
        (SELECT id FROM professorships WHERE subject_code = 'TA043' AND name = 'Cátedra Méndez'),
        (SELECT id FROM topics WHERE subject_code = 'TA043' AND name = 'Sincronización, Semáforos y Deadlocks'),
        'por que hay que poner while y no if en el cond_wait de monitores?',
        E'en la practica de sincronizacion cuando vimos productor-consumidor con mutex y condition variables, patricio remarco mil veces que si en el parcial ponemos:\nif (cantidad == 0) pthread_cond_wait(&hay_datos, &mutex);\nesta mal y te tachan todo el ejercicio, que va con while (cantidad == 0).\npero no termino de entender por que: si el productor produce un item y tira signal, despierta a un consumidor solo, como podria pasar que cuando ese consumidor se despierta cantidad vuelva a ser 0??',
        NULL, now() - interval '2 days'
    ) RETURNING id INTO p_id;

    INSERT INTO material_ratings (post_id, user_id, vote_type)
    SELECT p_id, id, 'LIKE' FROM users WHERE id <> u1 ORDER BY id LIMIT 17;

    INSERT INTO comments (post_id, author_id, body, created_at) VALUES (
        p_id, u11,
        E'pasa por dos cosas (porque pthreads usa semantica Mesa y no Hoare):\n1) cuando el productor hace signal y suelta el mutex, el consumidor C1 que estaba durmiendo pasa a ready esperando agarrar el mutex. pero nadie te garantiza que C1 agarre el mutex primero: si justo cae otro consumidor C2 nuevo a hacer lock(&mutex), el scheduler le puede dar el lock a C2 antes que a C1. entonces C2 ve que cantidad == 1, se come el item, deja cantidad == 0 y suelta el mutex. cuando por fin entra C1 y sale del cond_wait, si tenias un if sigue de largo y lee de un buffer vacio.\n2) ademas existen los spurious wakeups (despertares espurios): por como esta hecho futex en el kernel de linux, un hilo puede despertarse del wait sin que nadie haya tirado signal.\nasi que grabatelo a fuego: siempre while (!condicion) wait()',
        now() - interval '2 days' + interval '40 minutes'
    ) RETURNING id INTO c_id;
    INSERT INTO comment_ratings (comment_id, user_id, vote_type) SELECT c_id, id, 'LIKE' FROM users WHERE id <> u11 ORDER BY id LIMIT 24;
    INSERT INTO notifications (user_id, type, actor_id, post_id, comment_id, created_at) VALUES (u1, 'POST_COMMENTED', u11, p_id, c_id, now() - interval '2 days' + interval '40 minutes');

    INSERT INTO comments (post_id, author_id, body, created_at) VALUES (
        p_id, u17,
        'datazo para el parcial: siempre ponen un Verdadero/Falso de eso preguntando la diferencia entre monitor de Hoare y monitor de Mesa, con lo que te explico nico arriba ya lo tenes hecho',
        now() - interval '1 day'
    ) RETURNING id INTO c_id;
    INSERT INTO comment_ratings (comment_id, user_id, vote_type) SELECT c_id, id, 'LIKE' FROM users WHERE id <> u17 ORDER BY id LIMIT 6;

    -- ========================================================================
    -- EJEMPLO 8: Modelación Numérica / Fluidos (Cátedra Re / Otero)
    -- ========================================================================
    INSERT INTO posts (author_id, type, subject_code, professorship_id, topic_id, title, body, material_kind, created_at)
    VALUES (
        u3, 'QUESTION', 'CB051',
        (SELECT id FROM professorships WHERE subject_code = 'CB051' AND name = 'Cátedra Re / Otero'),
        (SELECT id FROM topics WHERE subject_code = 'CB051' AND name = 'Diferencias Finitas, Navier-Stokes y Sistemas Ralos'),
        'nos diverge la matriz del tp de flujo 2D en python + buscamos alguien de info para el grupo',
        E'buenas! somos dos de mecanica y una chica de civil haciendo el tp de simulacion de flujo en cavidad (lid-driven cavity) para Reynolds 1000.\ncuando discretizamos el termino convectivo con diferencias centradas se nos va todo al demonio y diverge a menos que pongamos una grilla gigante, pero en python con numpy nos tarda como 15 minutos cada corrida.\nalguno sabe si conviene cambiar a esquema upwind aunque meta difusion numerica o estamos armando mal el solver? y de paso si a alguien de informatica le copa sumarse al grupo para darnos una mano optimizando el codigo nos re sirve!!',
        NULL, now() - interval '3 days'
    ) RETURNING id INTO p_id;

    INSERT INTO material_ratings (post_id, user_id, vote_type)
    SELECT p_id, id, 'LIKE' FROM users WHERE id <> u3 ORDER BY id LIMIT 27;

    INSERT INTO comments (post_id, author_id, body, created_at) VALUES (
        p_id, u6,
        E'hola mateo! en hidraulica nos paso lo mismo cuando el numero de Peclet de la malla (u * dx / nu) pasa de 2. con diferencias centradas te quedan coeficientes negativos en la diagonal vecina y te aparecen oscilaciones por todos lados.\nsi no quieren que el upwind de orden 1 les planche todo el vortice secundario, usen un esquema hibrido (que cambia a upwind solo en las celdas donde Peclet > 2) y armen la matriz con scipy.sparse en formato CSR usando spsolve en vez de matriz densa de numpy, a nosotros nos bajo de 12 minutos a 3 segundos literal',
        now() - interval '3 days' + interval '2 hours'
    ) RETURNING id INTO c_id;
    INSERT INTO comment_ratings (comment_id, user_id, vote_type) SELECT c_id, id, 'LIKE' FROM users WHERE id <> u6 ORDER BY id LIMIT 19;
    INSERT INTO notifications (user_id, type, actor_id, post_id, comment_id, created_at) VALUES (u3, 'POST_COMMENTED', u6, p_id, c_id, now() - interval '3 days' + interval '2 hours');

    INSERT INTO comments (post_id, author_id, body, created_at) VALUES (
        p_id, u2,
        'que buen tema de tp! yo soy de informatica pero sigo el foro porque el cuatri pasado hice el tp de concurrente paralelizando mallas de fluidos. si tienen dos for anidados en python recorriendo los nodos i, j para armar o iterar gauss-seidel, importen numba y ponganle arriba @njit(parallel=True) a la funcion: se los compila a codigo maquina como si fuera C sin tocar nada y vuela. ahi te mando mail mateo por si todavia tienen lugar en el grupo!',
        now() - interval '2 days'
    ) RETURNING id INTO c_id;
    INSERT INTO comment_ratings (comment_id, user_id, vote_type) SELECT c_id, id, 'LIKE' FROM users WHERE id <> u2 ORDER BY id LIMIT 15;

    -- ========================================================================
    -- EJEMPLO 9: Probabilidad y Estadística (Foro General) - Colab TCL y Markov
    -- ========================================================================
    INSERT INTO posts (author_id, type, subject_code, professorship_id, topic_id, title, body, material_kind, created_at)
    VALUES (
        u2, 'MATERIAL', 'CB003',
        (SELECT id FROM professorships WHERE subject_code = 'CB003' AND name = 'Foro General · Probabilidad y Estadística'),
        (SELECT id FROM topics WHERE subject_code = 'CB003' AND name = 'TCL, Estimación y Cadenas de Markov'),
        'Colab con calculadora de distribuciones + 20 ejercicios resueltos de TCL y Markov',
        E'buenas, les dejo un google colab y el repo de github que fui armando mientras hacia las guias (sirve para perez, bello, kornblit, sosa, etc).\ntiene dos partes:\n1) un script chiquito con scipy.stats para sacar las probabilidades y cuantiles de normal, chi cuadrado, t-student, poisson, binomial y gamma sin tener que andar interpolando en la tabla de papel mientras hacen la guia.\n2) 20 ejercicios resueltos de procesos de poisson, cadenas de markov (como armar la matriz P y sacar el vector estacionario pi = pi * P sin hacer mil cuentas) y TCL con correccion por continuidad.',
        'APUNTE', now() - interval '5 days'
    ) RETURNING id INTO p_id;

    INSERT INTO post_links (post_id, url) VALUES
        (p_id, 'https://github.com/vcorrea-fiuba/proba-fiuba-notebooks'),
        (p_id, 'https://colab.research.google.com/drive/1probaFiubaTCLMarkov2026');

    INSERT INTO material_ratings (post_id, user_id, vote_type)
    SELECT p_id, id, 'LIKE' FROM users WHERE id <> u2 ORDER BY id LIMIT 37;
    INSERT INTO material_ratings (post_id, user_id, vote_type)
    SELECT p_id, id, 'DISLIKE' FROM users WHERE id <> u2 AND id NOT IN (SELECT user_id FROM material_ratings WHERE post_id = p_id) ORDER BY id LIMIT 1;

    INSERT INTO comments (post_id, author_id, body, created_at) VALUES (
        p_id, u8,
        'genia total!! igual ojo para los que cursan en kornblit o bello: bajense al celu la app "Probability Distributions" (la del iconito naranja) que los profes te dejan usarla en el parcial en modo avion en vez de llevar las hojas impresas',
        now() - interval '4 days'
    ) RETURNING id INTO c_id;
    INSERT INTO comment_ratings (comment_id, user_id, vote_type) SELECT c_id, id, 'LIKE' FROM users WHERE id <> u8 ORDER BY id LIMIT 9;

    INSERT INTO comments (post_id, author_id, body, created_at) VALUES (
        p_id, u13,
        'en perez tambien dejan usar la app del celu! lo que si piden que escribas en la hoja el planteo de estandarizacion P(Z <= (x - mu)/sigma) antes de poner el numerito',
        now() - interval '3 days'
    ) RETURNING id INTO c_id;
    INSERT INTO comment_ratings (comment_id, user_id, vote_type) SELECT c_id, id, 'LIKE' FROM users WHERE id <> u13 ORDER BY id LIMIT 4;

    -- ========================================================================
    -- EJEMPLO 10: Gestión (Cátedra Fontela) - Velocity y recorte de alcance
    -- ========================================================================
    INSERT INTO posts (author_id, type, subject_code, professorship_id, topic_id, title, body, material_kind, created_at)
    VALUES (
        u18, 'QUESTION', 'TC017',
        (SELECT id FROM professorships WHERE subject_code = 'TC017' AND name = 'Cátedra Fontela'),
        (SELECT id FROM topics WHERE subject_code = 'TC017' AND name = 'Metodologías Ágiles'),
        'si partimos una historia a mitad del sprint por alcance, suma a la velocity o pasa como carry over?',
        E'buenas! estamos preparando la presentacion de la review del sprint para mañana y nos quedo una duda con las metricas del informe.\nteniamos una historia grande que incluia rediseñar unas tablas para un grafo y armar el feed, pero hablando con el PO decidimos acotar el alcance en este sprint a dejar el modelo analizado y poblar con datos dummy para la demo, dejando la implementacion pesada para el proximo sprint.\nen el grafico de velocity y burndown, contamos los story points de la parte que si entregamos hoy o en scrum puro cuenta 0 por no ser la historia original entera??',
        NULL, now() - interval '1 day'
    ) RETURNING id INTO p_id;

    INSERT INTO material_ratings (post_id, user_id, vote_type)
    SELECT p_id, id, 'LIKE' FROM users WHERE id <> u18 ORDER BY id LIMIT 24;

    INSERT INTO comments (post_id, author_id, body, created_at) VALUES (
        p_id, u2,
        E'mira en las defensas con moises y marcelo schenone siempre aclaran esto: en scrum no existe el "50% hecho" si una historia queda a mitad de camino sin valor entregable (ahi si suma 0 a la velocity del sprint y pasa entera como carry-over).\nPERO si ustedes negociaron con el PO hacer un split (dividir la historia en dos historias mas chicas donde la primera tiene su propia Definition of Done cerrada, por ejemplo tener la base consistente y los datos listos para mostrar en la review, y la segunda queda en el product backlog para el sprint que viene), entonces la primera historia SI esta Done al 100% con su re-estimacion y suma a la velocity!\nexpliquen ese recorte de alcance en las slides de la demo porque les encanta que muestren como gestionaron el riesgo para llegar al sprint goal',
        now() - interval '21 hours'
    ) RETURNING id INTO c_id;
    INSERT INTO comment_ratings (comment_id, user_id, vote_type) SELECT c_id, id, 'LIKE' FROM users WHERE id <> u2 ORDER BY id LIMIT 20;
    INSERT INTO notifications (user_id, type, actor_id, post_id, comment_id, created_at) VALUES (u18, 'POST_COMMENTED', u2, p_id, c_id, now() - interval '21 hours');

    INSERT INTO comments (post_id, author_id, body, created_at) VALUES (
        p_id, u5,
        'tal cual, a nosotros en el sprint 2 nos paso igual con el modulo de autenticacion y marcelo nos felicito por haber partido la historia a tiempo en vez de llegar a la review con todo roto sin integrar',
        now() - interval '18 hours'
    ) RETURNING id INTO c_id;
    INSERT INTO comment_ratings (comment_id, user_id, vote_type) SELECT c_id, id, 'LIKE' FROM users WHERE id <> u5 ORDER BY id LIMIT 6;

    -- ========================================================================
    -- EJEMPLO 11: Programación Concurrente (Cátedra Deymonnaz) - Rust mpsc
    -- ========================================================================
    INSERT INTO posts (author_id, type, subject_code, professorship_id, topic_id, title, body, material_kind, created_at)
    VALUES (
        u1, 'QUESTION', 'TB026',
        (SELECT id FROM professorships WHERE subject_code = 'TB026' AND name = 'Cátedra Deymonnaz'),
        (SELECT id FROM topics WHERE subject_code = 'TB026' AND name = 'Modelos de Concurrencia en Rust'),
        'el borrow checker no me deja mover el receiver de un mpsc::channel adentro de varios threads',
        E'estoy armando el pool de workers para el tp individual en rust y quiero que 4 threads consuman tareas de la misma cola. cree un mpsc::channel() pero cuando quiero clonar el Receiver (rx) para pasarselo a cada thread::spawn me dice que Receiver no implementa Clone (solo Sender es clonable).\nle mande Arc<Mutex<Receiver<Tarea>>> y compila, pero me hace ruido meter un mutex alrededor de un canal... esta bien hacer eso para la catedra o me van a matar en la correccion??',
        NULL, now() - interval '2 days'
    ) RETURNING id INTO p_id;

    INSERT INTO material_ratings (post_id, user_id, vote_type)
    SELECT p_id, id, 'LIKE' FROM users WHERE id <> u1 ORDER BY id LIMIT 21;

    INSERT INTO comments (post_id, author_id, body, created_at) VALUES (
        p_id, u11,
        E'es totalmente valido y de hecho es el patron que muestra el libro oficial de Rust (The Rust Programming Language, cap 20 cuando arman el ThreadPool del servidor web)!\nel canal de la libreria estandar se llama mpsc justamente por Multiple Producer, Single Consumer. como en la consigna del tp no nos dejan usar crates externos tipo crossbeam-channel (que si tiene mpmc), la unica forma con std de tener multiples consumidores sacando de la misma cola es envolver el rx en Arc<Mutex<mpsc::Receiver<T>>>.\nlo unico que se fijan mucho ariel y pablo al corregir es que sueltes el lock del mutex ANTES de ponerte a ejecutar la tarea pesada:\nhaces let tarea = rx.lock().unwrap().recv(); y que el MutexGuard muera ahi mismo antes de procesar la tarea, sino serializas todos los workers y te queda secuencial jajaja',
        now() - interval '2 days' + interval '1 hour'
    ) RETURNING id INTO c_id;
    INSERT INTO comment_ratings (comment_id, user_id, vote_type) SELECT c_id, id, 'LIKE' FROM users WHERE id <> u11 ORDER BY id LIMIT 26;
    INSERT INTO notifications (user_id, type, actor_id, post_id, comment_id, created_at) VALUES (u1, 'POST_COMMENTED', u11, p_id, c_id, now() - interval '2 days' + interval '1 hour');

    INSERT INTO comments (post_id, author_id, body, created_at) VALUES (
        p_id, u14,
        'ojo con lo que dice nico al final!! si pones match rx.lock().unwrap().recv() { Ok(tarea) => procesar(tarea) ... } el temporal del MutexGuard vive durante todo el match entero hasta la llave de cierre y te bloquea a los otros 3 threads mientras corre procesar(tarea). guarda el resultado del recv() en una variable let antes del match!',
        now() - interval '1 day'
    ) RETURNING id INTO c_id;
    INSERT INTO comment_ratings (comment_id, user_id, vote_type) SELECT c_id, id, 'LIKE' FROM users WHERE id <> u14 ORDER BY id LIMIT 8;

    -- ========================================================================
    -- EJEMPLO 12: Física para Informática (Cátedra Sorichetti) - Apunte Maxwell
    -- ========================================================================
    INSERT INTO posts (author_id, type, subject_code, professorship_id, topic_id, title, body, material_kind, created_at)
    VALUES (
        u16, 'MATERIAL', 'CB024',
        (SELECT id FROM professorships WHERE subject_code = 'CB024' AND name = 'Cátedra Sorichetti'),
        (SELECT id FROM topics WHERE subject_code = 'CB024' AND name = 'Ecuaciones de Maxwell, Inducción y Ondas'),
        'Apunte pasado en limpio de Ley de Faraday-Lenz, circuitos RL/RC y ecuaciones de Maxwell',
        E'holaa, les comparto mis apuntes de la segunda parte de la materia escaneados con camscanner. tienen toda la teoria que dio patricio en clase sobre induccion electromagnetica, corriente de desplazamiento de maxwell y los ejercicios tipo parcial de espira entrando en un campo magnetico variable.\ntambien agregue al final las equivalencias de unidades porque siempre me olvido que daba Weber por segundo jajaja',
        'APUNTE', now() - interval '7 days'
    ) RETURNING id INTO p_id;

    INSERT INTO post_links (post_id, url) VALUES
        (p_id, 'https://drive.google.com/file/d/1fisicaInfoMaxwellFaraday2026/view');

    INSERT INTO material_ratings (post_id, user_id, vote_type)
    SELECT p_id, id, 'LIKE' FROM users WHERE id <> u16 ORDER BY id LIMIT 29;

    INSERT INTO comments (post_id, author_id, body, created_at) VALUES (
        p_id, u13,
        'que prolijidad por favor, se entiende mil veces mejor que mis garabatos. gracias abril!!',
        now() - interval '5 days'
    ) RETURNING id INTO c_id;
    INSERT INTO comment_ratings (comment_id, user_id, vote_type) SELECT c_id, id, 'LIKE' FROM users WHERE id <> u13 ORDER BY id LIMIT 7;

    INSERT INTO comments (post_id, author_id, body, created_at) VALUES (
        p_id, u9,
        'consulta medio boba, para los que cursan con matteo entra ondas electromagneticas en el 2do parcial o pasa directo para el coloquio?',
        now() - interval '4 days' - interval '2 hours'
    ) RETURNING id INTO c_id;
    INSERT INTO comment_ratings (comment_id, user_id, vote_type) SELECT c_id, id, 'LIKE' FROM users WHERE id <> u9 ORDER BY id LIMIT 3;

    INSERT INTO comments (post_id, author_id, body, created_at) VALUES (
        p_id, u16,
        '@Bautista en matteo suele entrar hasta circuitos RLC y Faraday en el parcial, ondas lo preguntan conceptual en el final/integrador!',
        now() - interval '4 days'
    ) RETURNING id INTO c_id;
    INSERT INTO comment_ratings (comment_id, user_id, vote_type) SELECT c_id, id, 'LIKE' FROM users WHERE id <> u16 ORDER BY id LIMIT 5;

    -- ========================================================================
    -- EJEMPLO 13: Fundamentos de Programación (Foro General) - Cátedras
    -- ========================================================================
    INSERT INTO posts (author_id, type, subject_code, professorship_id, topic_id, title, body, material_kind, created_at)
    VALUES (
        u9, 'QUESTION', 'TB021',
        (SELECT id FROM professorships WHERE subject_code = 'TB021' AND name = 'Foro General · Fundamentos de Programación'),
        (SELECT id FROM topics WHERE subject_code = 'TB021' AND name = 'General'),
        'referencias de catedras para fundamentos (essaya vs mendez vs guarna)?',
        E'buenas! termine el cbc ahora y es mi primer cuatri en la facu, no conozco a nadie todavia. tengo que elegir comision para fundamentos de programacion y me quedan bien de horario essaya, mendez y guarna.\nyo vi un poquito de python en pensamiento computacional pero casi nada. cual recomiendan para aprender bien sin morir en el intento para despues pasar a algoritmos??',
        NULL, now() - interval '5 days'
    ) RETURNING id INTO p_id;

    INSERT INTO material_ratings (post_id, user_id, vote_type)
    SELECT p_id, id, 'LIKE' FROM users WHERE id <> u9 ORDER BY id LIMIT 31;
    INSERT INTO material_ratings (post_id, user_id, vote_type)
    SELECT p_id, id, 'DISLIKE' FROM users WHERE id <> u9 AND id NOT IN (SELECT user_id FROM material_ratings WHERE post_id = p_id) ORDER BY id LIMIT 2;

    INSERT INTO comments (post_id, author_id, body, created_at) VALUES (
        p_id, u14,
        E'bienvenido a fiuba bauti!! mira te resumo las 3 porque tengo amigos que cursaron en todas:\n- Essaya / Azcurra / Guarna siguen el mismo programa unificado en Python: tenes 3 parcialitos y 3 TPs (el ultimo suele ser un juego con interfaz grafica tipo Sokoban o Tetris). Te hacen escribir mucho codigo desde el dia 1, los ayudantes te corrigen estilo de codigo linea por linea y salis super afilado para cuando en Algoritmos (CB100) pasas a C con Buchwald o Juarez. Es intensa pero si llevas las entregas al dia aprobas seguro.\n- Mendez: ven C desde el principio en vez de Python. Es mucho mas tranquila en cuanto a carga de los TPs y Mariano es un copado total explicando, pero tenes que lidiar con punteros y memoria desde el primer cuatri. Si despues vas a hacer Algoritmos en la catedra Mendez te re conviene seguir esa linea; si en Algoritmos queres ir a Buchwald te conviene mil veces hacer Essaya o Guarna para acostumbrarte al ritmo de entregas y RPL.',
        now() - interval '5 days' + interval '3 hours'
    ) RETURNING id INTO c_id;
    INSERT INTO comment_ratings (comment_id, user_id, vote_type) SELECT c_id, id, 'LIKE' FROM users WHERE id <> u14 ORDER BY id LIMIT 28;
    INSERT INTO notifications (user_id, type, actor_id, post_id, comment_id, created_at) VALUES (u9, 'POST_COMMENTED', u14, p_id, c_id, now() - interval '5 days' + interval '3 hours');

    INSERT INTO comments (post_id, author_id, body, created_at) VALUES (
        p_id, u12,
        'confirmo lo de guarna! pablo explica con una paciencia infinita para los que venimos del cbc sin saber programar nada, anotate ahi de cabeza',
        now() - interval '4 days' - interval '5 hours'
    ) RETURNING id INTO c_id;
    INSERT INTO comment_ratings (comment_id, user_id, vote_type) SELECT c_id, id, 'LIKE' FROM users WHERE id <> u12 ORDER BY id LIMIT 9;

    INSERT INTO comments (post_id, author_id, body, created_at) VALUES (
        p_id, u1,
        'anotate en cualquiera si al final aprendes todo por youtube con midudev o haciendo leetcode',
        now() - interval '4 days'
    ) RETURNING id INTO c_id;
    INSERT INTO comment_ratings (comment_id, user_id, vote_type) SELECT c_id, id, 'LIKE' FROM users WHERE id <> u1 ORDER BY id LIMIT 2;
    INSERT INTO comment_ratings (comment_id, user_id, vote_type) SELECT c_id, id, 'DISLIKE' FROM users WHERE id <> u1 AND id NOT IN (SELECT user_id FROM comment_ratings WHERE comment_id = c_id) ORDER BY id LIMIT 6;

    -- ========================================================================
    -- EJEMPLO 14: Organización del Computador (Cátedra Volpi) - RISC-V ra
    -- ========================================================================
    INSERT INTO posts (author_id, type, subject_code, professorship_id, topic_id, title, body, material_kind, created_at)
    VALUES (
        u8, 'QUESTION', 'TB023',
        (SELECT id FROM professorships WHERE subject_code = 'TB023' AND name = 'Cátedra Volpi'),
        (SELECT id FROM topics WHERE subject_code = 'TB023' AND name = 'Assembler RISC-V y Convención de Llamada'),
        'en RISC-V hace falta guardar ra en el stack si mi funcion no llama a ninguna otra?',
        E'estoy haciendo los ejercicios de subrutinas en assembler RISC-V para el parcial y veo que en algunos resueltos al principio hacen:\naddi sp, sp, -16\nsw ra, 12(sp)\npero en otros ni tocan el sp. si mi funcion es una funcion hoja (no tiene ningun jal adentro), me bajan puntos si no guardo ra en el stack o al reves me bajan por guardarlo al cohete??',
        NULL, now() - interval '2 days'
    ) RETURNING id INTO p_id;

    INSERT INTO material_ratings (post_id, user_id, vote_type)
    SELECT p_id, id, 'LIKE' FROM users WHERE id <> u8 ORDER BY id LIMIT 16;

    INSERT INTO comments (post_id, author_id, body, created_at) VALUES (
        p_id, u17,
        E'en una funcion hoja (leaf procedure) NO hace falta guardar ra en el stack porque nadie te lo va a pisar! de hecho en los parciales de volpi y de benitez a veces te ponen como restriccion "sin realizar accesos innecesarios a memoria", y si armas stack frame para guardar ra en una funcion hoja que solo usa registros temporales (t0..t6) y argumentos (a0..a7) te descuentan puntos por hacer sw/lw de mas.\n\nahora: si tu funcion es recursiva o llama a otra funcion con jal, o si necesitas usar algun registro salvado (s0..s11), ahi SI o SI tenes que restar al sp (acordate que en RISC-V el sp siempre se mantiene alineado a multiplos de 16 bytes por convencion ABI!) y guardar ra y los sX que toques.',
        now() - interval '2 days' + interval '1 hour'
    ) RETURNING id INTO c_id;
    INSERT INTO comment_ratings (comment_id, user_id, vote_type) SELECT c_id, id, 'LIKE' FROM users WHERE id <> u17 ORDER BY id LIMIT 22;
    INSERT INTO notifications (user_id, type, actor_id, post_id, comment_id, created_at) VALUES (u8, 'POST_COMMENTED', u17, p_id, c_id, now() - interval '2 days' + interval '1 hour');

    INSERT INTO comments (post_id, author_id, body, created_at) VALUES (
        p_id, u11,
        'ojo con eso que tiro ramiro del alineamiento a 16 bytes: aunque solo tengas que guardar ra (que ocupa 4 bytes en RV32 o 8 en RV64), en varias comisiones te piden que hagas addi sp, sp, -16 igual para respetar la convencion estandar. preguntale al ayudante de tu mesa antes de entregar por las dudas',
        now() - interval '1 day'
    ) RETURNING id INTO c_id;
    INSERT INTO comment_ratings (comment_id, user_id, vote_type) SELECT c_id, id, 'LIKE' FROM users WHERE id <> u11 ORDER BY id LIMIT 7;

    -- ========================================================================
    -- EJEMPLO 15: Paradigmas de Programación (Cátedra Sánchez) - Reduce
    -- ========================================================================
    INSERT INTO posts (author_id, type, subject_code, professorship_id, topic_id, title, body, material_kind, created_at)
    VALUES (
        u18, 'QUESTION', 'TB025',
        (SELECT id FROM professorships WHERE subject_code = 'TB025' AND name = 'Cátedra Sánchez'),
        (SELECT id FROM topics WHERE subject_code = 'TB025' AND name = 'Programación Funcional (Inmutabilidad, Map, Filter, Reduce)'),
        'como evitar usar recursividad explicita cuando necesito acumular dos cosas a la vez en funcional?',
        E'buenas! me rebotaron la preentrega del tp de funcional porque en una funcion use recursion con loop / recur para ir llevando un contador y un mapa acumulado al mismo tiempo, y el corrector me puso "resolver con funciones de orden superior (map/filter/reduce) sin recursion explicita".\nsi reduce recibe una funcion de dos parametros (fn [acum elem] ...) como hago para devolver dos valores distintos en el acumulador sin usar variables mutables??',
        NULL, now() - interval '3 days'
    ) RETURNING id INTO p_id;

    INSERT INTO material_ratings (post_id, user_id, vote_type)
    SELECT p_id, id, 'LIKE' FROM users WHERE id <> u18 ORDER BY id LIMIT 18;

    INSERT INTO comments (post_id, author_id, body, created_at) VALUES (
        p_id, u2,
        E'el acumulador de reduce puede ser cualquier estructura inmutable! no tiene por que ser un numero solo.\npodes pasar como valor inicial del reduce un vector de dos elementos [0 {}] o un mapa {:contador 0 :resultado {}} y usar destructuring en los parametros de la funcion anonima:\n(reduce (fn [[cont mapa] elem] [(inc cont) (assoc mapa elem cont)]) [0 {}] coleccion)\ny si encima lo que querias hacer era simplemente tener el indice mientras recorres, chusmea (map-indexed vector coleccion) que ya te devuelve los pares [indice elemento] servidos en bandeja y no tenes ni que llevar el contador a mano!',
        now() - interval '3 days' + interval '2 hours'
    ) RETURNING id INTO c_id;
    INSERT INTO comment_ratings (comment_id, user_id, vote_type) SELECT c_id, id, 'LIKE' FROM users WHERE id <> u2 ORDER BY id LIMIT 19;
    INSERT INTO notifications (user_id, type, actor_id, post_id, comment_id, created_at) VALUES (u18, 'POST_COMMENTED', u2, p_id, c_id, now() - interval '3 days' + interval '2 hours');

    INSERT INTO comments (post_id, author_id, body, created_at) VALUES (
        p_id, u18,
        'no sabia que existia map-indexed!! me quedo en una sola linea con eso e into {}, gracias valen sos lo mas',
        now() - interval '2 days'
    ) RETURNING id INTO c_id;
    INSERT INTO comment_ratings (comment_id, user_id, vote_type) SELECT c_id, id, 'LIKE' FROM users WHERE id <> u18 ORDER BY id LIMIT 4;

    -- ========================================================================
    -- EJEMPLO 16: Redes (Cátedra Álvarez Hamelin) - Wireshark y TCP
    -- ========================================================================
    INSERT INTO posts (author_id, type, subject_code, professorship_id, topic_id, title, body, material_kind, created_at)
    VALUES (
        u11, 'MATERIAL', 'TA048',
        (SELECT id FROM professorships WHERE subject_code = 'TA048' AND name = 'Cátedra Álvarez Hamelin'),
        (SELECT id FROM topics WHERE subject_code = 'TA048' AND name = 'Capa de Transporte (TCP / UDP) y Ruteo IP'),
        'Machete de filtros de Wireshark + Resumen de TCP (Tahoe, Reno, ventana deslizante y fragmentacion IP)',
        E'gente les dejo un repo donde subi los graficos de control de congestion de TCP (slow start, congestion avoidance, fast retransmit y fast recovery diferenciando bien TCP Tahoe vs TCP Reno que siempre entra un ejercicio de graficar cwnd en funcion de los RTT) y un txt con todos los filtros de wireshark y comandos de mininet/ip route para el laboratorio.\nfijense que en el ej de fragmentacion IP de la guia hay una trampa porque el offset se mide en bloques de 8 bytes y hay que restar los 20 bytes del header IP antes de dividir!',
        'RESUMEN', now() - interval '4 days'
    ) RETURNING id INTO p_id;

    INSERT INTO post_links (post_id, url) VALUES
        (p_id, 'https://github.com/nzulaica-fiuba/redes-tcp-wireshark-apuntes');

    INSERT INTO material_ratings (post_id, user_id, vote_type)
    SELECT p_id, id, 'LIKE' FROM users WHERE id <> u11 ORDER BY id LIMIT 35;

    INSERT INTO comments (post_id, author_id, body, created_at) VALUES (
        p_id, u17,
        'clave lo del offset de fragmentacion dividido 8, en el parcialito del cuatri pasado caimos la mitad del aula con eso porque daba con coma si no elegias un multiplo de 8 para los datos del primer fragmento',
        now() - interval '3 days'
    ) RETURNING id INTO c_id;
    INSERT INTO comment_ratings (comment_id, user_id, vote_type) SELECT c_id, id, 'LIKE' FROM users WHERE id <> u17 ORDER BY id LIMIT 11;

    INSERT INTO comments (post_id, author_id, body, created_at) VALUES (
        p_id, u4,
        'gracias nico!! el cuadro comparativo de cuando baja ssthresh a la mitad y cwnd a 1 MSS vs cuando baja cwnd = ssthresh por 3 ACKs duplicados esta buenisimo',
        now() - interval '2 days'
    ) RETURNING id INTO c_id;
    INSERT INTO comment_ratings (comment_id, user_id, vote_type) SELECT c_id, id, 'LIKE' FROM users WHERE id <> u4 ORDER BY id LIMIT 5;

    -- ========================================================================
    -- EJEMPLO 17: Ingeniería de Software I (Cátedra Villagra) - Modelo de Dominio
    -- ========================================================================
    INSERT INTO posts (author_id, type, subject_code, professorship_id, topic_id, title, body, material_kind, created_at)
    VALUES (
        u12, 'QUESTION', 'TA046',
        (SELECT id FROM professorships WHERE subject_code = 'TA046' AND name = 'Cátedra Villagra'),
        (SELECT id FROM topics WHERE subject_code = 'TA046' AND name = 'Análisis Orientado a Objetos y UML'),
        'en el modelo de dominio conceptual van metodos o claves foraneas??',
        E'buenas, estamos cerrando la entrega 1 del tp y en el grupo nos estamos peleando por el diagrama del modelo de dominio.\nuno de los chicos le puso id_cliente: int a la clase Pedido y metodos tipo calcularTotal(), pero para mi eso iba recien en el diagrama de clases de diseño y en el modelo de dominio solo iban atributos conceptuales sin tipos de programacion. como lo corrigen en villagra??',
        NULL, now() - interval '3 days'
    ) RETURNING id INTO p_id;

    INSERT INTO material_ratings (post_id, user_id, vote_type)
    SELECT p_id, id, 'LIKE' FROM users WHERE id <> u12 ORDER BY id LIMIT 14;

    INSERT INTO comments (post_id, author_id, body, created_at) VALUES (
        p_id, u14,
        E'tenes razon vos rocio! saquenle ya mismo los id_xxx y los metodos al modelo de dominio porque en villagra te lo rebotan directo si parece un DER de base de datos o un diagrama de clases de software.\nen el modelo de dominio (siguiendo a Larman):\n- son conceptos del mundo del problema, NO clases de software, asi que la tercera cajita de metodos va vacia (o directamente dibujan las cajas con 2 compartimentos: nombre y atributos).\n- la relacion entre Pedido y Cliente ya esta representada por la linea de asociacion con su multiplicidad (1 a *), ponerle un atributo id_cliente adentro de Pedido es duplicar la asociacion como si fueran tablas SQL y es el error nro 1 que marcan en las correcciones.',
        now() - interval '3 days' + interval '1 hour'
    ) RETURNING id INTO c_id;
    INSERT INTO comment_ratings (comment_id, user_id, vote_type) SELECT c_id, id, 'LIKE' FROM users WHERE id <> u14 ORDER BY id LIMIT 17;
    INSERT INTO notifications (user_id, type, actor_id, post_id, comment_id, created_at) VALUES (u12, 'POST_COMMENTED', u14, p_id, c_id, now() - interval '3 days' + interval '1 hour');

    INSERT INTO comments (post_id, author_id, body, created_at) VALUES (
        p_id, u18,
        'tampoco pongan clases tipo "ControladorVenta" o "BaseDeDatos" en el modelo de dominio! solo cosas del negocio real',
        now() - interval '2 days'
    ) RETURNING id INTO c_id;
    INSERT INTO comment_ratings (comment_id, user_id, vote_type) SELECT c_id, id, 'LIKE' FROM users WHERE id <> u18 ORDER BY id LIMIT 6;

    -- ========================================================================
    -- EJEMPLO 18: Análisis Matemático III (Foro General) - Residuos y Laplace
    -- ========================================================================
    INSERT INTO posts (author_id, type, subject_code, professorship_id, topic_id, title, body, material_kind, created_at)
    VALUES (
        u7, 'MATERIAL', 'CB005',
        (SELECT id FROM professorships WHERE subject_code = 'CB005' AND name = 'Foro General · Análisis Matemático III'),
        (SELECT id FROM topics WHERE subject_code = 'CB005' AND name = 'Variable Compleja, Series de Laurent y Residuos'),
        'Ejercicios resueltos de integrales reales por Teorema de los Residuos y Transformada Z / Laplace',
        E'buenas, como vi que casi no hay material subido de analisis III les paso un pdf con 18 ejercicios resueltos de las guias de murmis y de gonzalez.\nexplique bien paso a paso como elegir el contorno (la semicircunferencia superior o el contorno con muesca cuando tenes un polo simple justo sobre el eje real usando el lema de las indentaciones) y como clasificar singularidades aisladas (evitable, polo de orden m o esencial) sin tener que desarrollar toda la serie de laurent entera cuando no te la piden.',
        'EJERCICIO_RESUELTO', now() - interval '6 days'
    ) RETURNING id INTO p_id;

    INSERT INTO post_links (post_id, url) VALUES
        (p_id, 'https://drive.google.com/file/d/1am3ResiduosLaplaceFiuba2026/view');

    INSERT INTO material_ratings (post_id, user_id, vote_type)
    SELECT p_id, id, 'LIKE' FROM users WHERE id <> u7 ORDER BY id LIMIT 33;

    INSERT INTO comments (post_id, author_id, body, created_at) VALUES (
        p_id, u13,
        'uhh franco te pasaste, en electricista e ingenieria electronica necesitamos esto como el agua y nunca nadie sube nada de AM3. el truco para sacar el residuo de un cociente P(z)/Q(z) como P(z0)/Q''(z0) cuando es un cero simple de Q ahorra media hora de cuentas',
        now() - interval '5 days'
    ) RETURNING id INTO c_id;
    INSERT INTO comment_ratings (comment_id, user_id, vote_type) SELECT c_id, id, 'LIKE' FROM users WHERE id <> u13 ORDER BY id LIMIT 10;

    INSERT INTO comments (post_id, author_id, body, created_at) VALUES (
        p_id, u10,
        'gracias!! la parte de antitransformada de laplace usando residuos al final me re sirvio para control de procesos tambien',
        now() - interval '4 days'
    ) RETURNING id INTO c_id;
    INSERT INTO comment_ratings (comment_id, user_id, vote_type) SELECT c_id, id, 'LIKE' FROM users WHERE id <> u10 ORDER BY id LIMIT 4;

    -- ========================================================================
    -- EJEMPLO 19: Ciencia de Datos (Cátedra Martinelli) - Data Leakage en Kaggle
    -- ========================================================================
    INSERT INTO posts (author_id, type, subject_code, professorship_id, topic_id, title, body, material_kind, created_at)
    VALUES (
        u4, 'QUESTION', 'TA047',
        (SELECT id FROM professorships WHERE subject_code = 'TA047' AND name = 'Cátedra Martinelli'),
        (SELECT id FROM topics WHERE subject_code = 'TA047' AND name = 'Validación Cruzada, Feature Engineering y Modelos de Ensamble'),
        'nos da 0.99 de AUC-ROC en validacion local con XGBoost pero en el leaderboard de Kaggle nos cae a 0.64',
        E'buenas! estamos con la competencia de kaggle del tp2 y nos esta pasando algo rarisimo. armamos un par de features de target encoding sobre las columnas categoricas y llenamos los nulos con el promedio, despues hicimos train_test_split y GridSearchCV con XGBoost y en validacion nos da 0.99 de ROC AUC, pero cuando subimos el csv de predicciones de test a kaggle nos da 0.64 (peor que el baseline).\ncomo puede haber tanta diferencia??',
        NULL, now() - interval '2 days'
    ) RETURNING id INTO p_id;

    INSERT INTO material_ratings (post_id, user_id, vote_type)
    SELECT p_id, id, 'LIKE' FROM users WHERE id <> u4 ORDER BY id LIMIT 23;

    INSERT INTO comments (post_id, author_id, body, created_at) VALUES (
        p_id, u2,
        E'tienen un data leakage gigante por hacer el target encoding y la imputacion de nulos ANTES del train_test_split!!\nsi calculas el promedio del target por categoria sobre todo el dataset entero y recien despues separas en train y val, las filas de validacion ya tienen filtrada adentro la informacion de su propio target (y en el GridSearchCV pasa lo mismo entre los folds si no metes el preprocesamiento adentro de un Pipeline de scikit-learn).\nademas si una categoria tiene pocas apariciones, el modelo memoriza el promedio exacto de esa fila y por eso te clava 0.99 en local y se destruye en el set de test de kaggle.\nhagan primero el split, metan el TargetEncoder (con smoothing!) y el SimpleImputer adentro de un sklearn.pipeline.Pipeline y pasenle ese pipeline entero al GridSearchCV, van a ver que el score local baja a ~0.82 pero en kaggle les sube un monton',
        now() - interval '2 days' + interval '35 minutes'
    ) RETURNING id INTO c_id;
    INSERT INTO comment_ratings (comment_id, user_id, vote_type) SELECT c_id, id, 'LIKE' FROM users WHERE id <> u2 ORDER BY id LIMIT 27;
    INSERT INTO notifications (user_id, type, actor_id, post_id, comment_id, created_at) VALUES (u4, 'POST_COMMENTED', u2, p_id, c_id, now() - interval '2 days' + interval '35 minutes');

    INSERT INTO comments (post_id, author_id, body, created_at) VALUES (
        p_id, u11,
        'fijense tambien si el dataset tiene una columna de fecha! si en el test de kaggle estan prediciendo el ultimo mes futuro pero ustedes hicieron un split aleatorio comun en vez de un split temporal (TimeSeriesSplit), estan entrenando con datos del futuro para predecir el pasado',
        now() - interval '1 day'
    ) RETURNING id INTO c_id;
    INSERT INTO comment_ratings (comment_id, user_id, vote_type) SELECT c_id, id, 'LIKE' FROM users WHERE id <> u11 ORDER BY id LIMIT 9;

    -- ========================================================================
    -- EJEMPLO 20: Álgebra Lineal (Foro General) - Autovalores de matriz 3x3
    -- ========================================================================
    INSERT INTO posts (author_id, type, subject_code, professorship_id, topic_id, title, body, material_kind, created_at)
    VALUES (
        u10, 'QUESTION', 'CB002',
        (SELECT id FROM professorships WHERE subject_code = 'CB002' AND name = 'Foro General · Álgebra Lineal'),
        (SELECT id FROM topics WHERE subject_code = 'CB002' AND name = 'Autovalores, Autovectores y Diagonalización'),
        'si una matriz real de 3x3 tiene determinante negativo, puede no tener ningun autovalor real??',
        E'estoy practicando los verdadero o falso de final y hay uno que dice: "Sea A en R^(3x3) tal que det(A) = -5. Entonces A es diagonalizable en R".\nyo se que es falso porque puede tener autovalores complejos o multiplicidad geometrica menor a la algebraica, pero mi duda es: para armar un contraejemplo, puedo poner una matriz de 3x3 que tenga los 3 autovalores complejos y ninguno real?? o si o si tiene que tener al menos uno real?',
        NULL, now() - interval '1 day'
    ) RETURNING id INTO p_id;

    INSERT INTO material_ratings (post_id, user_id, vote_type)
    SELECT p_id, id, 'LIKE' FROM users WHERE id <> u10 ORDER BY id LIMIT 19;

    INSERT INTO comments (post_id, author_id, body, created_at) VALUES (
        p_id, u7,
        E'si o si tiene al menos un autovalor real (y encima negativo)!\npensalo asi: como A es de 3x3 con coeficientes reales, su polinomio caracteristico tiene grado 3 (impar) y coeficientes reales. las raices complejas de un polinomio real vienen siempre de a pares conjugados (a + bi y a - bi), asi que nunca podes tener 3 complejas: o tenes 3 reales, o tenes 2 complejas conjugadas y 1 real.\ny como det(A) = lambda_1 * lambda_2 * lambda_3 = -5 < 0, y el producto de dos complejos conjugados da (a^2 + b^2) > 0, el autovalor real que queda suelto tiene que ser negativo si o si.\n\npara armar el contraejemplo bien facil de que NO es diagonalizable en R, ponete una matriz triangular con tres autovalores reales (por ejemplo -5, 1 y 1 en la diagonal) y metele un 1 arriba del segundo 1 para que el autovalor 1 tenga multiplicidad algebraica 2 pero geometrica 1:\n[-5  0  0]\n[ 0  1  1]\n[ 0  0  1]\nesa tiene det = -5 y no es diagonalizable!',
        now() - interval '22 hours'
    ) RETURNING id INTO c_id;
    INSERT INTO comment_ratings (comment_id, user_id, vote_type) SELECT c_id, id, 'LIKE' FROM users WHERE id <> u7 ORDER BY id LIMIT 22;
    INSERT INTO notifications (user_id, type, actor_id, post_id, comment_id, created_at) VALUES (u10, 'POST_COMMENTED', u7, p_id, c_id, now() - interval '22 hours');

    INSERT INTO comments (post_id, author_id, body, created_at) VALUES (
        p_id, u6,
        'otro contraejemplo re lindo usando una rotacion en R2 es poner en el bloque de arriba a la izquierda la rotacion de 90 grados [0 -1; 1 0] (que no tiene autovalores reales porque su polinomio es lambda^2 + 1) y abajo a la derecha el -5. tiene det = 1 * (-5) = -5 y no es diagonalizable en R porque le faltan autovalores reales',
        now() - interval '20 hours'
    ) RETURNING id INTO c_id;
    INSERT INTO comment_ratings (comment_id, user_id, vote_type) SELECT c_id, id, 'LIKE' FROM users WHERE id <> u6 ORDER BY id LIMIT 8;

END $$;
-- ============================================================================
-- V9__seed_more_forum_dummy_data.sql
-- Poblado adicional de usuarios (U19..U38), publicaciones y respuestas
-- únicamente sobre los foros/cátedras que ya existen en la base de datos.
-- NO crea nuevos forum_subjects ni nuevos professorships.
-- ============================================================================

-- ----------------------------------------------------------------------------
-- 1. 20 Usuarios adicionales (U19..U38) con su personal_data
-- ----------------------------------------------------------------------------
INSERT INTO users (google_id, onboarding_completed, created_at, updated_at) VALUES
    ('seed-u19-fcapra',      true, now() - interval '28 days', now() - interval '28 days'),
    ('seed-u20-cdimatteo',   true, now() - interval '28 days', now() - interval '28 days'),
    ('seed-u21-msantoni',    true, now() - interval '27 days', now() - interval '27 days'),
    ('seed-u22-abocaccio',   true, now() - interval '27 days', now() - interval '27 days'),
    ('seed-u23-jchelala',    true, now() - interval '26 days', now() - interval '26 days'),
    ('seed-u24-gdebenedetti',true, now() - interval '26 days', now() - interval '26 days'),
    ('seed-u25-jtaras',      true, now() - interval '25 days', now() - interval '25 days'),
    ('seed-u26-kspasiuk',    true, now() - interval '25 days', now() - interval '25 days'),
    ('seed-u27-mbilbao',     true, now() - interval '24 days', now() - interval '24 days'),
    ('seed-u28-clago',       true, now() - interval '24 days', now() - interval '24 days'),
    ('seed-u29-mnaftali',    true, now() - interval '23 days', now() - interval '23 days'),
    ('seed-u30-lsalluzzi',   true, now() - interval '23 days', now() - interval '23 days'),
    ('seed-u31-ltorres',     true, now() - interval '22 days', now() - interval '22 days'),
    ('seed-u32-mferrero',    true, now() - interval '22 days', now() - interval '22 days'),
    ('seed-u33-dschwarz',    true, now() - interval '21 days', now() - interval '21 days'),
    ('seed-u34-bgarcia',     true, now() - interval '21 days', now() - interval '21 days'),
    ('seed-u35-nlongo',      true, now() - interval '20 days', now() - interval '20 days'),
    ('seed-u36-mhorn',       true, now() - interval '20 days', now() - interval '20 days'),
    ('seed-u37-tnocetti',    true, now() - interval '19 days', now() - interval '19 days'),
    ('seed-u38-iehrlich',    true, now() - interval '19 days', now() - interval '19 days')
ON CONFLICT (google_id) DO NOTHING;

INSERT INTO personal_data (user_id, institutional_email, padron, first_name, last_name, career_code, bio)
SELECT u.id, v.email, v.padron, v.first_name, v.last_name, v.career_code, v.bio
FROM (VALUES
    ('seed-u19-fcapra',       'fcapra@fi.uba.ar',       '110311', 'Franco',    'Capra',        '036', 'Cursando Informática en Paseo Colón.'),
    ('seed-u20-cdimatteo',    'cdimatteo@fi.uba.ar',    '111045', 'Carolina',  'Di Matteo',    '036', 'Estudiante de Ingeniería en Informática.'),
    ('seed-u21-msantoni',     'msantoni@fi.uba.ar',     '109822', 'Mauro',     'Santoni',      '018', 'Licenciatura en Análisis de Sistemas.'),
    ('seed-u22-abocaccio',    'abocaccio@fi.uba.ar',    '111590', 'Agustina',  'Bocaccio',     '036', 'Informática FIUBA. Sobreviviendo a los TPs.'),
    ('seed-u23-jchelala',     'jchelala@fi.uba.ar',     '108410', 'Juan Cruz', 'Chelala',      '025', 'Ingeniería Industrial.'),
    ('seed-u24-gdebenedetti', 'gdebenedetti@fi.uba.ar', '109230', 'Guido',     'De Benedetti', '036', 'Ingeniería en Informática.'),
    ('seed-u25-jtaras',       'jtaras@fi.uba.ar',       '110774', 'Julieta',   'Taras',        '036', 'Cursando 3er año de Informática.'),
    ('seed-u26-kspasiuk',     'kspasiuk@fi.uba.ar',     '109912', 'Kevin',     'Spasiuk',      '036', 'Backend, Docker y mates amargos.'),
    ('seed-u27-mbilbao',      'mbilbao@fi.uba.ar',      '111308', 'Iñaki',     'Bilbao',       '026', 'Ingeniería Mecánica.'),
    ('seed-u28-clago',        'clago@fi.uba.ar',        '110560', 'Catalina',  'Lago',         '020', 'Ingeniería Civil.'),
    ('seed-u29-mnaftali',     'mnaftali@fi.uba.ar',     '109441', 'Maia',      'Naftali',      '036', 'Programación funcional y paradigmas.'),
    ('seed-u30-lsalluzzi',    'lsalluzzi@fi.uba.ar',    '110998', 'Luca',      'Salluzzi',     '036', 'Ingeniería en Informática.'),
    ('seed-u31-ltorres',      'ltorres@fi.uba.ar',      '112115', 'Lucila',    'Trinchina',    '028', 'Ingeniería Química.'),
    ('seed-u32-mferrero',     'mferrero@fi.uba.ar',     '108765', 'Máximo',    'Ferrero',      '025', 'Ingeniería Industrial.'),
    ('seed-u33-dschwarz',     'dschwarz@fi.uba.ar',     '111670', 'Germán',    'Sosa',         '022', 'Ingeniería Electricista.'),
    ('seed-u34-bgarcia',      'bgarcia@fi.uba.ar',      '110204', 'Bianca',    'García',       '090', 'Bioingeniería.'),
    ('seed-u35-nlongo',       'nlongo@fi.uba.ar',       '109611', 'Nicolás',   'Longo',        '036', 'Sistemas Distribuidos y Concurrencia.'),
    ('seed-u36-mhorn',        'mhorn@fi.uba.ar',        '110845', 'Agustín',   'Horn',         '023', 'Ingeniería Electrónica.'),
    ('seed-u37-tnocetti',     'tnocetti@fi.uba.ar',     '111489', 'Tomás',     'Nocetti',      '036', 'Ingeniería en Informática.'),
    ('seed-u38-iehrlich',     'iehrlich@fi.uba.ar',     '110032', 'Iván',      'Erlich',       '036', 'C++, Rust y Taller de Programación.')
) AS v(google_id, email, padron, first_name, last_name, career_code, bio)
JOIN users u ON u.google_id = v.google_id
ON CONFLICT (user_id) DO NOTHING;

-- ----------------------------------------------------------------------------
-- 2. Nuevas publicaciones y respuestas en los foros existentes
-- ----------------------------------------------------------------------------
DO $$
DECLARE
    u1  BIGINT; u2  BIGINT; u3  BIGINT; u4  BIGINT; u5  BIGINT; u6  BIGINT;
    u7  BIGINT; u8  BIGINT; u9  BIGINT; u10 BIGINT; u11 BIGINT; u12 BIGINT;
    u13 BIGINT; u14 BIGINT; u15 BIGINT; u16 BIGINT; u17 BIGINT; u18 BIGINT;
    u19 BIGINT; u20 BIGINT; u21 BIGINT; u22 BIGINT; u23 BIGINT; u24 BIGINT;
    u25 BIGINT; u26 BIGINT; u27 BIGINT; u28 BIGINT; u29 BIGINT; u30 BIGINT;
    u31 BIGINT; u32 BIGINT; u33 BIGINT; u34 BIGINT; u35 BIGINT; u36 BIGINT;
    u37 BIGINT; u38 BIGINT;

    p_id BIGINT;
    c_id BIGINT;
BEGIN
    SELECT id INTO u1  FROM users WHERE google_id = 'seed-u1-tszejnfeld';
    SELECT id INTO u2  FROM users WHERE google_id = 'seed-u2-vcorrea';
    SELECT id INTO u3  FROM users WHERE google_id = 'seed-u3-mcapon';
    SELECT id INTO u4  FROM users WHERE google_id = 'seed-u4-jponti';
    SELECT id INTO u5  FROM users WHERE google_id = 'seed-u5-lrial';
    SELECT id INTO u6  FROM users WHERE google_id = 'seed-u6-sklinger';
    SELECT id INTO u7  FROM users WHERE google_id = 'seed-u7-fbarreneche';
    SELECT id INTO u8  FROM users WHERE google_id = 'seed-u8-czaccaria';
    SELECT id INTO u9  FROM users WHERE google_id = 'seed-u9-bmerlo';
    SELECT id INTO u10 FROM users WHERE google_id = 'seed-u10-mllasat';
    SELECT id INTO u11 FROM users WHERE google_id = 'seed-u11-nzulaica';
    SELECT id INTO u12 FROM users WHERE google_id = 'seed-u12-rblazquez';
    SELECT id INTO u13 FROM users WHERE google_id = 'seed-u13-jmendana';
    SELECT id INTO u14 FROM users WHERE google_id = 'seed-u14-surbano';
    SELECT id INTO u15 FROM users WHERE google_id = 'seed-u15-lciapponi';
    SELECT id INTO u16 FROM users WHERE google_id = 'seed-u16-adiazm';
    SELECT id INTO u17 FROM users WHERE google_id = 'seed-u17-rberruezo';
    SELECT id INTO u18 FROM users WHERE google_id = 'seed-u18-pgaddi';
    SELECT id INTO u19 FROM users WHERE google_id = 'seed-u19-fcapra';
    SELECT id INTO u20 FROM users WHERE google_id = 'seed-u20-cdimatteo';
    SELECT id INTO u21 FROM users WHERE google_id = 'seed-u21-msantoni';
    SELECT id INTO u22 FROM users WHERE google_id = 'seed-u22-abocaccio';
    SELECT id INTO u23 FROM users WHERE google_id = 'seed-u23-jchelala';
    SELECT id INTO u24 FROM users WHERE google_id = 'seed-u24-gdebenedetti';
    SELECT id INTO u25 FROM users WHERE google_id = 'seed-u25-jtaras';
    SELECT id INTO u26 FROM users WHERE google_id = 'seed-u26-kspasiuk';
    SELECT id INTO u27 FROM users WHERE google_id = 'seed-u27-mbilbao';
    SELECT id INTO u28 FROM users WHERE google_id = 'seed-u28-clago';
    SELECT id INTO u29 FROM users WHERE google_id = 'seed-u29-mnaftali';
    SELECT id INTO u30 FROM users WHERE google_id = 'seed-u30-lsalluzzi';
    SELECT id INTO u31 FROM users WHERE google_id = 'seed-u31-ltorres';
    SELECT id INTO u32 FROM users WHERE google_id = 'seed-u32-mferrero';
    SELECT id INTO u33 FROM users WHERE google_id = 'seed-u33-dschwarz';
    SELECT id INTO u34 FROM users WHERE google_id = 'seed-u34-bgarcia';
    SELECT id INTO u35 FROM users WHERE google_id = 'seed-u35-nlongo';
    SELECT id INTO u36 FROM users WHERE google_id = 'seed-u36-mhorn';
    SELECT id INTO u37 FROM users WHERE google_id = 'seed-u37-tnocetti';
    SELECT id INTO u38 FROM users WHERE google_id = 'seed-u38-iehrlich';

    IF EXISTS (SELECT 1 FROM posts WHERE title = 'alguien me explica como parametrizar la interseccion de dos cilindros?') THEN
        RETURN;
    END IF;

    -- ========================================================================
    -- POST 21: CB001 · Foro General · Análisis Matemático II
    -- ========================================================================
    INSERT INTO posts (author_id, type, subject_code, professorship_id, topic_id, title, body, material_kind, created_at)
    VALUES (
        u27, 'QUESTION', 'CB001',
        (SELECT id FROM professorships WHERE subject_code = 'CB001' AND name = 'Foro General · Análisis Matemático II'),
        (SELECT id FROM topics WHERE subject_code = 'CB001' AND name = 'Integrales de Superficie y Teoremas Integrales'),
        'alguien me explica como parametrizar la interseccion de dos cilindros?',
        E'buenas! estoy con el ej 14 de la guia de stokes y me pide la circulacion en la curva interseccion entre x^2 + y^2 = 4 y x^2 + z^2 = 4 en el primer octante.\nsiempre que tengo cilindro con plano uso cos(t) y sen(t) y despejo la otra, pero aca como las dos son cuadraticas si pongo x = 2 cos(t) me queda z = 2 cos(t) tambien?? me re marie con el dibujo',
        NULL, now() - interval '6 days'
    ) RETURNING id INTO p_id;
    INSERT INTO material_ratings (post_id, user_id, vote_type) SELECT p_id, id, 'LIKE' FROM users WHERE id <> u27 ORDER BY id LIMIT 16;

    INSERT INTO comments (post_id, author_id, body, created_at) VALUES (
        p_id, u28,
        E'sii exacto! si estas en el primer octante donde x, y, z >= 0, al restar las dos ecuaciones te queda y^2 - z^2 = 0, y como son positivos te queda y = z (o sea la curva vive sobre el plano y = z!).\nentonces parametrizas re facil:\nx(t) = 2 cos(t)\ny(t) = 2 sen(t)\nz(t) = 2 sen(t)\ncon t entre 0 y pi/2 porque es primer octante. fijate que si haces x^2 + z^2 te da 4 cos^2 + 4 sen^2 = 4 asi que verifica las dos superficies',
        now() - interval '6 days' + interval '45 minutes'
    ) RETURNING id INTO c_id;
    INSERT INTO comment_ratings (comment_id, user_id, vote_type) SELECT c_id, id, 'LIKE' FROM users WHERE id <> u28 ORDER BY id LIMIT 21;

    INSERT INTO comments (post_id, author_id, body, created_at) VALUES (
        p_id, u15,
        'mejor todavia: como la curva vive en el plano y = z, si te piden circulacion por stokes ni parametrices la curva, usa como superficie el pedazo de plano z = y adentro del cilindro x^2 + y^2 <= 4! la normal del plano es constante (0, -1, 1) y la integral doble sale en dos patadas',
        now() - interval '5 days' - interval '3 hours'
    ) RETURNING id INTO c_id;
    INSERT INTO comment_ratings (comment_id, user_id, vote_type) SELECT c_id, id, 'LIKE' FROM users WHERE id <> u15 ORDER BY id LIMIT 14;

    INSERT INTO comments (post_id, author_id, body, created_at) VALUES (
        p_id, u27,
        'nooo mira lo facil que quedaba restando las ecuaciones, estuve media hora queriendo despejar con raiz cuadrada. gracias cata y lauta!!',
        now() - interval '5 days'
    ) RETURNING id INTO c_id;
    INSERT INTO comment_ratings (comment_id, user_id, vote_type) SELECT c_id, id, 'LIKE' FROM users WHERE id <> u27 ORDER BY id LIMIT 3;

    -- ========================================================================
    -- POST 22: CB001 · Foro General · Análisis Matemático II (Material)
    -- ========================================================================
    INSERT INTO posts (author_id, type, subject_code, professorship_id, topic_id, title, body, material_kind, created_at)
    VALUES (
        u28, 'MATERIAL', 'CB001',
        (SELECT id FROM professorships WHERE subject_code = 'CB001' AND name = 'Foro General · Análisis Matemático II'),
        (SELECT id FROM topics WHERE subject_code = 'CB001' AND name = 'Diferenciabilidad, Taylor y Extremos'),
        'Resumen de graficos de cuadricas + cambio a cilindricas y esfericas con jacobianos',
        E'les dejo una hoja A4 que me hice con todos los graficos de conos, paraboloides, hiperboloides de una y dos hojas y como quedan las ecuaciones cuando estan desplazados.\natras le puse la tablita de coordenadas polares, cilindricas (r, tita, z) y esfericas (ro, fi, tita) con el dibujo de donde se mide cada angulo en FIUBA porque en algunos videos de youtube miden fi al reves y despues te dan mal los limites',
        'RESUMEN', now() - interval '8 days'
    ) RETURNING id INTO p_id;
    INSERT INTO post_links (post_id, url) VALUES (p_id, 'https://drive.google.com/file/d/1cuadricasYCoordenadasAM2Fiuba/view');
    INSERT INTO material_ratings (post_id, user_id, vote_type) SELECT p_id, id, 'LIKE' FROM users WHERE id <> u28 ORDER BY id LIMIT 39;

    INSERT INTO comments (post_id, author_id, body, created_at) VALUES (
        p_id, u19,
        'gracias!! me re confundia el angulo fi de esfericas cuando el cono corta a una esfera desplazada en z, con el dibujito se ve re claro que sale con cos(fi)',
        now() - interval '7 days'
    ) RETURNING id INTO c_id;
    INSERT INTO comment_ratings (comment_id, user_id, vote_type) SELECT c_id, id, 'LIKE' FROM users WHERE id <> u19 ORDER BY id LIMIT 8;

    INSERT INTO comments (post_id, author_id, body, created_at) VALUES (
        p_id, u31,
        'impreso y plastificado para la cartuchera jajaja mil gracias cata',
        now() - interval '6 days'
    ) RETURNING id INTO c_id;
    INSERT INTO comment_ratings (comment_id, user_id, vote_type) SELECT c_id, id, 'LIKE' FROM users WHERE id <> u31 ORDER BY id LIMIT 4;

    -- ========================================================================
    -- POST 23: CB001 · Cátedra Mancilla Aguilar
    -- ========================================================================
    INSERT INTO posts (author_id, type, subject_code, professorship_id, topic_id, title, body, material_kind, created_at)
    VALUES (
        u19, 'QUESTION', 'CB001',
        (SELECT id FROM professorships WHERE subject_code = 'CB001' AND name = 'Cátedra Mancilla Aguilar'),
        (SELECT id FROM topics WHERE subject_code = 'CB001' AND name = 'Diferenciabilidad, Taylor y Extremos'),
        'para demostrar que f no es diferenciable en (0,0) alcanza con que no exista una derivada direccional?',
        E'buenas! en un parcial viejo de mancilla dan una funcion partida y piden analizar diferenciabilidad en el (0,0).\nyo calcule por definicion la derivada direccional para un versor generico (a,b) y vi que cuando a != 0 y b != 0 el limite ni siquiera existe (o no es lineal en a y b). con eso ya puedo poner directamente "no es diferenciable" o en esta catedra quieren si o si que plantee el limite de la definicion de diferenciabilidad con la norma??',
        NULL, now() - interval '3 days'
    ) RETURNING id INTO p_id;
    INSERT INTO material_ratings (post_id, user_id, vote_type) SELECT p_id, id, 'LIKE' FROM users WHERE id <> u19 ORDER BY id LIMIT 14;

    INSERT INTO comments (post_id, author_id, body, created_at) VALUES (
        p_id, u15,
        E'alcanza totalmente! por teorema, si f es diferenciable en P0 entonces existen TODAS las derivadas direccionales en P0 y ademas cumplen f''(P0, v) = grad(f)(P0) * v.\nasi que por contrarreciproco tenes 3 formas rapidas de refutar diferenciabilidad que en mancilla te toman como validas:\n1) que f no sea continua en P0\n2) que no exista alguna derivada direccional\n3) que existan todas pero que f''(P0, v) no sea igual al producto escalar del gradiente por v.\nel limite largo con la norma de (h,k) solo tenes que hacerlo cuando TODAS las condiciones necesarias dan bien y tenes que probar que efectivamente SI es diferenciable (o cuando el candidato falla recien ahi)',
        now() - interval '3 days' + interval '30 minutes'
    ) RETURNING id INTO c_id;
    INSERT INTO comment_ratings (comment_id, user_id, vote_type) SELECT c_id, id, 'LIKE' FROM users WHERE id <> u15 ORDER BY id LIMIT 19;

    INSERT INTO comments (post_id, author_id, body, created_at) VALUES (
        p_id, u20,
        'ojo igual en el parcial: si usas la 3) escribi la frase "como f es diferenciable => f''(P0,v) = grad f(P0) . v, y aca no se cumple, por contrarreciproco no es diferenciable". centeno dijo en clase que si tiras la cuenta sola sin enunciar la propiedad te bajan puntos',
        now() - interval '2 days'
    ) RETURNING id INTO c_id;
    INSERT INTO comment_ratings (comment_id, user_id, vote_type) SELECT c_id, id, 'LIKE' FROM users WHERE id <> u20 ORDER BY id LIMIT 11;

    -- ========================================================================
    -- POST 24: CB001 · Cátedra Mancilla Aguilar
    -- ========================================================================
    INSERT INTO posts (author_id, type, subject_code, professorship_id, topic_id, title, body, material_kind, created_at)
    VALUES (
        u20, 'QUESTION', 'CB001',
        (SELECT id FROM professorships WHERE subject_code = 'CB001' AND name = 'Cátedra Mancilla Aguilar'),
        (SELECT id FROM topics WHERE subject_code = 'CB001' AND name = 'General'),
        'a que hora y en que aula es el recuperatorio del jueves?',
        E'chicos alguno anoto en que aula de paseo colon nos toca el recuperatorio del 1er parcial este jueves?? en el campus pusieron 14hs pero dejaron "aula a confirmar" y no mandaron mail todavia',
        NULL, now() - interval '1 day'
    ) RETURNING id INTO p_id;
    INSERT INTO material_ratings (post_id, user_id, vote_type) SELECT p_id, id, 'LIKE' FROM users WHERE id <> u20 ORDER BY id LIMIT 9;

    INSERT INTO comments (post_id, author_id, body, created_at) VALUES (
        p_id, u3,
        'ayer en la practica mendieta dijo que pedian la 301 y la 305 del 3er piso! igual dijo que estemos 13:45 en el hall del 3er piso que pegan las listas por apellido en la puerta',
        now() - interval '20 hours'
    ) RETURNING id INTO c_id;
    INSERT INTO comment_ratings (comment_id, user_id, vote_type) SELECT c_id, id, 'LIKE' FROM users WHERE id <> u3 ORDER BY id LIMIT 12;

    INSERT INTO comments (post_id, author_id, body, created_at) VALUES (
        p_id, u20,
        'genial mateo, me salvaste porque iba a ir directo al 5to piso como la otra vez. gracias!!',
        now() - interval '18 hours'
    ) RETURNING id INTO c_id;
    INSERT INTO comment_ratings (comment_id, user_id, vote_type) SELECT c_id, id, 'LIKE' FROM users WHERE id <> u20 ORDER BY id LIMIT 2;

    -- ========================================================================
    -- POST 25: CB002 · Cátedra Vargas (Álgebra Lineal)
    -- ========================================================================
    INSERT INTO posts (author_id, type, subject_code, professorship_id, topic_id, title, body, material_kind, created_at)
    VALUES (
        u31, 'QUESTION', 'CB002',
        (SELECT id FROM professorships WHERE subject_code = 'CB002' AND name = 'Cátedra Vargas'),
        (SELECT id FROM topics WHERE subject_code = 'CB002' AND name = 'Subespacios y Producto Interno'),
        'duda con complemento ortogonal cuando el producto interno no es el canonico',
        E'buenas! estoy haciendo un parcial de vargas del año pasado donde definen el producto interno <x, y> = x^t * A * y con A = [2 1 0; 1 2 0; 0 0 3].\npiden hallar el complemento ortogonal de S = gen{(1, -1, 2)}.\nyo plantee (x1, x2, x3) . (1, -1, 2) = 0 como hacia en el cbc pero en la resolucion multiplican primero por la matriz A y les queda otro plano nada que ver. siempre que te cambian el producto interno hay que meter la matriz A en el medio para ortogonalidad??',
        NULL, now() - interval '4 days'
    ) RETURNING id INTO p_id;
    INSERT INTO material_ratings (post_id, user_id, vote_type) SELECT p_id, id, 'LIKE' FROM users WHERE id <> u31 ORDER BY id LIMIT 18;

    INSERT INTO comments (post_id, author_id, body, created_at) VALUES (
        p_id, u4,
        E'sii claro! "ortogonal" significa que <u, v> = 0 con el producto interno que te define el ejercicio, NO con el producto escalar comun del cbc.\nsi el producto interno viene dado por una matriz simetrica definida positiva A, entonces:\n<x, v> = 0  <=>  x^t * A * v = 0\nel truquito para no hacer cuentas de mas es calcular primero w = A * v (multiplicas la matriz A por el generador de S), y recien a ese vector w le haces el producto escalar comun con (x1, x2, x3) = 0. ahi te sale la ecuacion del plano en 10 segundos!',
        now() - interval '4 days' + interval '30 minutes'
    ) RETURNING id INTO c_id;
    INSERT INTO comment_ratings (comment_id, user_id, vote_type) SELECT c_id, id, 'LIKE' FROM users WHERE id <> u4 ORDER BY id LIMIT 23;

    INSERT INTO comments (post_id, author_id, body, created_at) VALUES (
        p_id, u34,
        'ojo tambien cuando en el punto b) te piden proyectar un vector sobre S con ese producto interno: en la formula de proyeccion <u, v> / <v, v> * v tenes que usar el producto interno con A tanto arriba como abajo en la norma al cuadrado!! es la trampa clasica de gabriela vargas',
        now() - interval '3 days'
    ) RETURNING id INTO c_id;
    INSERT INTO comment_ratings (comment_id, user_id, vote_type) SELECT c_id, id, 'LIKE' FROM users WHERE id <> u34 ORDER BY id LIMIT 11;

    -- ========================================================================
    -- POST 26: CB002 · Cátedra Vargas (Material)
    -- ========================================================================
    INSERT INTO posts (author_id, type, subject_code, professorship_id, topic_id, title, body, material_kind, created_at)
    VALUES (
        u23, 'MATERIAL', 'CB002',
        (SELECT id FROM professorships WHERE subject_code = 'CB002' AND name = 'Cátedra Vargas'),
        (SELECT id FROM topics WHERE subject_code = 'CB002' AND name = 'Transformaciones Lineales, Autovalores y SVD'),
        '4 parciales y 3 recuperatorios resueltos de Catedra Vargas / Torlasco (2025-2026)',
        E'buenas! subo los parciales que fuimos juntando en el grupo de whatsapp de la comision 01A de los lunes y miercoles a la mañana.\nestan resueltos por nosotros pero corregidos en clase practica con florencia torlasco y nora peralta. hay varios de hallar la matriz de una TL en bases distintas de la canonica M_BB''(T) y de roto-proyecciones en R3.',
        'EJERCICIO_RESUELTO', now() - interval '6 days'
    ) RETURNING id INTO p_id;
    INSERT INTO post_links (post_id, url) VALUES (p_id, 'https://drive.google.com/drive/folders/1vargasAlgebraLinealParciales2026');
    INSERT INTO material_ratings (post_id, user_id, vote_type) SELECT p_id, id, 'LIKE' FROM users WHERE id <> u23 ORDER BY id LIMIT 31;

    INSERT INTO comments (post_id, author_id, body, created_at) VALUES (
        p_id, u31,
        'uhh me viene barbaro juan cruz, estaba buscando justo ejercicios de M_BB''(T) con polinomios y matrices de 2x2 que en la guia hay re poquitos',
        now() - interval '5 days'
    ) RETURNING id INTO c_id;
    INSERT INTO comment_ratings (comment_id, user_id, vote_type) SELECT c_id, id, 'LIKE' FROM users WHERE id <> u31 ORDER BY id LIMIT 6;

    INSERT INTO comments (post_id, author_id, body, created_at) VALUES (
        p_id, u9,
        'gracias!! el recuperatorio 2 tiene exactamente el ejercicio de distancia de un punto a un subespacio que hicieron ayer en el pizarron',
        now() - interval '4 days'
    ) RETURNING id INTO c_id;
    INSERT INTO comment_ratings (comment_id, user_id, vote_type) SELECT c_id, id, 'LIKE' FROM users WHERE id <> u9 ORDER BY id LIMIT 4;

    -- ========================================================================
    -- POST 27: CB003 · Cátedra Pérez (Probabilidad y Estadística)
    -- ========================================================================
    INSERT INTO posts (author_id, type, subject_code, professorship_id, topic_id, title, body, material_kind, created_at)
    VALUES (
        u34, 'QUESTION', 'CB003',
        (SELECT id FROM professorships WHERE subject_code = 'CB003' AND name = 'Cátedra Pérez'),
        (SELECT id FROM topics WHERE subject_code = 'CB003' AND name = 'Variables Aleatorias y Distribuciones'),
        'cuando se usa hipergeometrica vs binomial si el enunciado dice que sacan piezas de un lote?',
        E'hola! en la guia 2 hay dos ejercicios seguidos de control de calidad donde sacan 5 piezas de un lote para ver cuantas son defectuosas.\nen el 12 usan binomial y en el 13 usan hipergeometrica y ninguno de los dos dice explicitamente "con reposicion" o "sin reposicion". cual es el criterio que toma silvia perez en el parcial para saber cual plantear??',
        NULL, now() - interval '5 days'
    ) RETURNING id INTO p_id;
    INSERT INTO material_ratings (post_id, user_id, vote_type) SELECT p_id, id, 'LIKE' FROM users WHERE id <> u34 ORDER BY id LIMIT 19;

    INSERT INTO comments (post_id, author_id, body, created_at) VALUES (
        p_id, u13,
        E'silvia lo explico el martes en la teorica! fijate si te dan el tamaño finito N del lote o no:\n- si te dicen "se eligen 5 piezas de un lote de 40 piezas donde hay 6 defectuosas", al no reponer cambia la probabilidad en cada extraccion y como N=40 es chico vas SI o SI con Hipergeometrica(N=40, K=6, n=5).\n- en cambio si te dicen "una maquina produce un 15% de piezas defectuosas y se toman 5 piezas al azar de la produccion", se asume poblacion infinita (o N gigante) asi que la probabilidad p=0.15 se mantiene constante en cada pieza e independiza los ensayos -> Binomial(n=5, p=0.15).\ny acordate que si N es muy grande respecto de n (n / N < 0.05) podes aproximar la hipergeometrica por una binomial con p = K/N!',
        now() - interval '5 days' + interval '1 hour'
    ) RETURNING id INTO c_id;
    INSERT INTO comment_ratings (comment_id, user_id, vote_type) SELECT c_id, id, 'LIKE' FROM users WHERE id <> u13 ORDER BY id LIMIT 24;

    INSERT INTO comments (post_id, author_id, body, created_at) VALUES (
        p_id, u34,
        'ahhh claro en el 12 no daban el total del lote sino solo el porcentaje historico de la maquina!! ahora tiene todo el sentido, gracias joaco!',
        now() - interval '4 days'
    ) RETURNING id INTO c_id;
    INSERT INTO comment_ratings (comment_id, user_id, vote_type) SELECT c_id, id, 'LIKE' FROM users WHERE id <> u34 ORDER BY id LIMIT 5;

    -- ========================================================================
    -- POST 28: CB003 · Cátedra Pérez (Material)
    -- ========================================================================
    INSERT INTO posts (author_id, type, subject_code, professorship_id, topic_id, title, body, material_kind, created_at)
    VALUES (
        u13, 'MATERIAL', 'CB003',
        (SELECT id FROM professorships WHERE subject_code = 'CB003' AND name = 'Cátedra Pérez'),
        (SELECT id FROM topics WHERE subject_code = 'CB003' AND name = 'TCL, Estimación y Cadenas de Markov'),
        'Finales y coloquios resueltos de Catedra Perez + Resumen de Propiedades de Esperanza y Varianza',
        E'subo un pdf que armamos con 8 coloquios/finales tomados por silvia perez y lucia alvarez ponte en las fechas de diciembre y febrero.\nincluye las demostraciones cortitas que suelen pedir en la parte teorica (desigualdad de chebyshev, funcion generatriz de momentos de la suma de independientes y propiedad de falta de memoria de la exponencial y geometrica).',
        'EJERCICIO_RESUELTO', now() - interval '7 days'
    ) RETURNING id INTO p_id;
    INSERT INTO post_links (post_id, url) VALUES (p_id, 'https://drive.google.com/file/d/1coloquiosPerezProbaFiuba/view');
    INSERT INTO material_ratings (post_id, user_id, vote_type) SELECT p_id, id, 'LIKE' FROM users WHERE id <> u13 ORDER BY id LIMIT 28;

    INSERT INTO comments (post_id, author_id, body, created_at) VALUES (
        p_id, u32,
        'oro en polvo joaquin, rindo el coloquio en el primer llamado y no encontraba por ningun lado que tomaban en la parte teorica',
        now() - interval '6 days'
    ) RETURNING id INTO c_id;
    INSERT INTO comment_ratings (comment_id, user_id, vote_type) SELECT c_id, id, 'LIKE' FROM users WHERE id <> u32 ORDER BY id LIMIT 7;

    -- ========================================================================
    -- POST 29: CB100 · Cátedra Buchwald (Algoritmos) - Complejidad / Grafos
    -- ========================================================================
    INSERT INTO posts (author_id, type, subject_code, professorship_id, topic_id, title, body, material_kind, created_at)
    VALUES (
        u22, 'QUESTION', 'CB100',
        (SELECT id FROM professorships WHERE subject_code = 'CB100' AND name = 'Cátedra Buchwald'),
        (SELECT id FROM topics WHERE subject_code = 'CB100' AND name = 'Árboles, Grafos y Complejidad'),
        'por que Dijkstra no funciona con aristas de peso negativo aunque no haya ciclos negativos?',
        E'estoy estudiando para el 3er parcialito y me quedo picando una duda de la clase de grafos.\nyo entiendo que si hay un ciclo negativo no existe camino minimo porque podes dar vueltas infinitas bajando el costo. pero si tengo un grafo dirigido SIN ciclos (un DAG) con una sola arista de peso -5, por que falla Dijkstra igual?? y que habria que usar en ese caso para que sea lo mas rapido posible?',
        NULL, now() - interval '3 days'
    ) RETURNING id INTO p_id;
    INSERT INTO material_ratings (post_id, user_id, vote_type) SELECT p_id, id, 'LIKE' FROM users WHERE id <> u22 ORDER BY id LIMIT 25;

    INSERT INTO comments (post_id, author_id, body, created_at) VALUES (
        p_id, u2,
        E'muy buena pregunta agus! Dijkstra falla porque es un algoritmo greedy que asume que cuando sacas un vertice u del heap de minimos, su distancia dist[u] ya es la definitiva y nunca mas vas a encontrar un camino mas corto hacia u (por eso lo marcas como visitado y no lo volves a procesar).\nesa invariante solo se cumple si todos los pesos son >= 0 (porque agregar mas aristas a un camino nunca lo puede achicar). si tenes una arista negativa (w -> u de peso -10), puede pasar que u salga primero del heap con costo 5, y mas tarde proceses w con costo 12 que al pasar por la arista de -10 llegaria a u con costo 2, pero u ya salio del heap!\n\ny ojo con la segunda pregunta que es re de parcial: si el grafo tiene pesos negativos en general usas Bellman-Ford que es O(V * E). PERO como dijiste que tu grafo es un DAG (dirigido aciclico), NO hace falta Bellman-Ford: sacas un Orden Topologico y relajas las aristas en ese orden en O(V + E) lineal, incluso con pesos negativos!',
        now() - interval '3 days' + interval '20 minutes'
    ) RETURNING id INTO c_id;
    INSERT INTO comment_ratings (comment_id, user_id, vote_type) SELECT c_id, id, 'LIKE' FROM users WHERE id <> u2 ORDER BY id LIMIT 31;

    INSERT INTO comments (post_id, author_id, body, created_at) VALUES (
        p_id, u30,
        'ese exacto ejercicio de camino minimo en un DAG con pesos negativos usando orden topologico en O(V + E) lo tomaron en el recuperatorio del cuatri pasado! tenganlo re presente',
        now() - interval '2 days'
    ) RETURNING id INTO c_id;
    INSERT INTO comment_ratings (comment_id, user_id, vote_type) SELECT c_id, id, 'LIKE' FROM users WHERE id <> u30 ORDER BY id LIMIT 13;

    -- ========================================================================
    -- POST 30: CB100 · Cátedra Buchwald (Material)
    -- ========================================================================
    INSERT INTO posts (author_id, type, subject_code, professorship_id, topic_id, title, body, material_kind, created_at)
    VALUES (
        u30, 'MATERIAL', 'CB100',
        (SELECT id FROM professorships WHERE subject_code = 'CB100' AND name = 'Cátedra Buchwald'),
        (SELECT id FROM topics WHERE subject_code = 'CB100' AND name = 'Árboles, Grafos y Complejidad'),
        'Tabla de complejidades de todos los TDAs + Guia de seguimiento de ABB, AVL, Heap y Grafos',
        E'buenas! arme un repo con apuntes y ejercicios tipo RPL / parcialito de los 3 temas de la materia:\n- Division y conquista (Teorema Maestro con 15 ejemplos raros donde tenes que hacer cambio de variable antes).\n- Arboles (primitivas de ABB/AVL/B y recorridos pre/in/post/por niveles).\n- Grafos (BFS, Dijkstra, Prim, Kruskal con Union-Find, Tarjan y Kosaraju para CFC).',
        'RESUMEN', now() - interval '5 days'
    ) RETURNING id INTO p_id;
    INSERT INTO post_links (post_id, url) VALUES (p_id, 'https://github.com/lsalluzzi-fiuba/algo2-buchwald-resumenes');
    INSERT INTO material_ratings (post_id, user_id, vote_type) SELECT p_id, id, 'LIKE' FROM users WHERE id <> u30 ORDER BY id LIMIT 44;

    INSERT INTO comments (post_id, author_id, body, created_at) VALUES (
        p_id, u22,
        'el paso a paso del algoritmo de Tarjan con el orden y el mas_bajo explicado con dibujos vale millones, nunca lo terminaba de enganchar en clase. gracias luca!!',
        now() - interval '4 days'
    ) RETURNING id INTO c_id;
    INSERT INTO comment_ratings (comment_id, user_id, vote_type) SELECT c_id, id, 'LIKE' FROM users WHERE id <> u22 ORDER BY id LIMIT 12;

    INSERT INTO comments (post_id, author_id, body, created_at) VALUES (
        p_id, u19,
        'che en el readme en la tabla de Hash cerrado pusiste que buscar en el peor caso es O(1) y es O(n) (O(1) es en promedio bajo hipotesis de hashing uniforme), por si lo queres corregir para que nadie meta la pata en el parcialito!',
        now() - interval '3 days'
    ) RETURNING id INTO c_id;
    INSERT INTO comment_ratings (comment_id, user_id, vote_type) SELECT c_id, id, 'LIKE' FROM users WHERE id <> u19 ORDER BY id LIMIT 8;

    -- ========================================================================
    -- POST 31: TA044 · Cátedra Román (Base de Datos) - Normalización 3FN vs FNBC
    -- ========================================================================
    INSERT INTO posts (author_id, type, subject_code, professorship_id, topic_id, title, body, material_kind, created_at)
    VALUES (
        u21, 'QUESTION', 'TA044',
        (SELECT id FROM professorships WHERE subject_code = 'TA044' AND name = 'Cátedra Román'),
        (SELECT id FROM topics WHERE subject_code = 'TA044' AND name = 'General'),
        'cuando descompongo a FNBC y pierdo una dependencia funcional, en el parcial dejo 3FN o FNBC?',
        E'estoy practicando normalizacion para el parcial y en un ejercicio me queda una relacion R(A, B, C) con F = {AB -> C, C -> B}.\nlas claves candidatas me dieron AB y AC, asi que esta en 3FN (porque B es primo) pero NO esta en FNBC porque C no es superclave.\nsi la parto en R1(C, B) y R2(A, C) me queda en FNBC sin perdida de informacion pero pierdo la dependencia AB -> C. en el examen que pretende lucas roman que hagamos en este caso??',
        NULL, now() - interval '3 days'
    ) RETURNING id INTO p_id;
    INSERT INTO material_ratings (post_id, user_id, vote_type) SELECT p_id, id, 'LIKE' FROM users WHERE id <> u21 ORDER BY id LIMIT 20;

    INSERT INTO comments (post_id, author_id, body, created_at) VALUES (
        p_id, u26,
        E'depende de lo que pida la consigna, pero lucas siempre dice que en el parcial escribas LAS DOS cosas para mostrar que entendes el trade-off:\n1) primero haces el algoritmo de descomposicion a 3FN (que te garantiza siempre union sin perdida Y preservacion de dependencias). aca como ya estaba en 3FN te queda R(A,B,C) igual.\n2) abajo pones: "Si se prioriza llegar a FNBC para eliminar toda redundancia causada por DF aunque no se preserve AB -> C, se descompone en R1(C,B) y R2(A,C)".\nhaciendo esa aclaracion de 2 renglones te ponen el 100% del puntaje sea cual sea el criterio de la grilla',
        now() - interval '3 days' + interval '40 minutes'
    ) RETURNING id INTO c_id;
    INSERT INTO comment_ratings (comment_id, user_id, vote_type) SELECT c_id, id, 'LIKE' FROM users WHERE id <> u26 ORDER BY id LIMIT 18;

    INSERT INTO comments (post_id, author_id, body, created_at) VALUES (
        p_id, u21,
        'buenisimo kevin, hago eso de dejar escritas las dos opciones justificando que se pierde AB -> C asi me aseguro el punto. gracias!!',
        now() - interval '2 days'
    ) RETURNING id INTO c_id;
    INSERT INTO comment_ratings (comment_id, user_id, vote_type) SELECT c_id, id, 'LIKE' FROM users WHERE id <> u21 ORDER BY id LIMIT 4;

    -- ========================================================================
    -- POST 32: TA044 · Cátedra Román (Material SQL y Álgebra Relacional)
    -- ========================================================================
    INSERT INTO posts (author_id, type, subject_code, professorship_id, topic_id, title, body, material_kind, created_at)
    VALUES (
        u26, 'MATERIAL', 'TA044',
        (SELECT id FROM professorships WHERE subject_code = 'TA044' AND name = 'Cátedra Román'),
        (SELECT id FROM topics WHERE subject_code = 'TA044' AND name = 'General'),
        'Guia de SQL + Algebra Relacional resuelta en Docker Postgres con dataset de prueba',
        E'arme un archivo init.sql con todas las tablas de la guia de proveedores, partes y proyectos cargadas con datos de ejemplo y las 35 consultas resueltas tanto en SQL como en Algebra Relacional y Calculo Relacional de Tuplas.\nsirve un monton para probar las queries con NOT EXISTS y HAVING COUNT(DISTINCT ...) en vivo y ver que te devuelven lo mismo.',
        'EJERCICIO_RESUELTO', now() - interval '4 days'
    ) RETURNING id INTO p_id;
    INSERT INTO post_links (post_id, url) VALUES (p_id, 'https://github.com/kspasiuk-fiuba/bdd-roman-sql-guia-docker');
    INSERT INTO material_ratings (post_id, user_id, vote_type) SELECT p_id, id, 'LIKE' FROM users WHERE id <> u26 ORDER BY id LIMIT 36;

    INSERT INTO comments (post_id, author_id, body, created_at) VALUES (
        p_id, u25,
        'sos un genio kevin, estaba probando mis queries en papel sin saber si andaban jajaja. ahora levanto el compose y las pruebo todas',
        now() - interval '3 days'
    ) RETURNING id INTO c_id;
    INSERT INTO comment_ratings (comment_id, user_id, vote_type) SELECT c_id, id, 'LIKE' FROM users WHERE id <> u25 ORDER BY id LIMIT 9;

    -- ========================================================================
    -- POST 33: TA043 · Cátedra Méndez (Sistemas Operativos) - Paginación multinivel
    -- ========================================================================
    INSERT INTO posts (author_id, type, subject_code, professorship_id, topic_id, title, body, material_kind, created_at)
    VALUES (
        u24, 'QUESTION', 'TA043',
        (SELECT id FROM professorships WHERE subject_code = 'TA043' AND name = 'Cátedra Méndez'),
        (SELECT id FROM topics WHERE subject_code = 'TA043' AND name = 'General'),
        'como saco cuantos bits van para cada nivel de la tabla de paginas si me dicen que cada tabla entra justo en un marco?',
        E'buenas! estoy haciendo los ejercicios de memoria virtual de parciales viejos de mendez. me dicen:\n- direcciones virtuales de 32 bits\n- paginas de 4 KB\n- cada entrada de la tabla de paginas (PTE) ocupa 4 bytes\n- cada tabla de cualquier nivel debe caber exactamente en una pagina.\ncomo deduzco de ahi cuantos niveles tiene y cuantos bits usa cada indice??',
        NULL, now() - interval '4 days'
    ) RETURNING id INTO p_id;
    INSERT INTO material_ratings (post_id, user_id, vote_type) SELECT p_id, id, 'LIKE' FROM users WHERE id <> u24 ORDER BY id LIMIT 21;

    INSERT INTO comments (post_id, author_id, body, created_at) VALUES (
        p_id, u35,
        E'sale siempre con la misma cuentita, miralo paso a paso:\n1) Tamaño de pagina = 4 KB = 2^12 bytes -> entonces los ultimos 12 bits de la direccion virtual son el OFFSET.\n2) Te quedan 32 - 12 = 20 bits para numerar paginas.\n3) Si una tabla tiene que entrar justo en una pagina de 4 KB (2^12 bytes) y cada entrada (PTE) mide 4 bytes (2^2 bytes), cuantas entradas entran por tabla??\n   2^12 / 2^2 = 2^10 = 1024 entradas por tabla.\n4) Para indexar 2^10 entradas necesitas exactamente 10 bits por nivel!\ncomo tenias 20 bits para paginas y cada nivel consume 10 bits, te quedan 2 niveles: 10 bits (Nivel 1) + 10 bits (Nivel 2) + 12 bits (Offset) = 32 bits (esquema clasico de x86 32-bit)',
        now() - interval '4 days' + interval '30 minutes'
    ) RETURNING id INTO c_id;
    INSERT INTO comment_ratings (comment_id, user_id, vote_type) SELECT c_id, id, 'LIKE' FROM users WHERE id <> u35 ORDER BY id LIMIT 27;

    INSERT INTO comments (post_id, author_id, body, created_at) VALUES (
        p_id, u24,
        'que claridad hermano, en 4 renglones me explicaste lo que no entendi en toda la clase del martes. gracias nico!!',
        now() - interval '3 days'
    ) RETURNING id INTO c_id;
    INSERT INTO comment_ratings (comment_id, user_id, vote_type) SELECT c_id, id, 'LIKE' FROM users WHERE id <> u24 ORDER BY id LIMIT 5;

    -- ========================================================================
    -- POST 34: TB021 · Foro General · Fundamentos de Programación - Recursión y archivos
    -- ========================================================================
    INSERT INTO posts (author_id, type, subject_code, professorship_id, topic_id, title, body, material_kind, created_at)
    VALUES (
        u20, 'QUESTION', 'TB021',
        (SELECT id FROM professorships WHERE subject_code = 'TB021' AND name = 'Foro General · Fundamentos de Programación'),
        (SELECT id FROM topics WHERE subject_code = 'TB021' AND name = 'General'),
        'en el parcialito 2 se puede usar readlines() para leer un csv o te bajan todo el punto?',
        E'gente consulta urgente que mañana rindo el parcialito de archivos y diccionarios! cuando practico en mi casa a veces hago `with open("datos.csv") as f: lineas = f.readlines()` pero un compañero me dijo que en la correccion si ven `readlines()` o `read()` te anulan el ejercicio por cargar todo el archivo en memoria. es tan asi??',
        NULL, now() - interval '2 days'
    ) RETURNING id INTO p_id;
    INSERT INTO material_ratings (post_id, user_id, vote_type) SELECT p_id, id, 'LIKE' FROM users WHERE id <> u20 ORDER BY id LIMIT 23;

    INSERT INTO comments (post_id, author_id, body, created_at) VALUES (
        p_id, u22,
        E'SII NO USES READLINES EN EL PARCIALITO!! tanto en essaya como en guarna y azcurra te lo marcan como error conceptual grave porque el archivo podria pesar 50 GB y no entrar en RAM.\nsiempre itera linea por linea directo sobre el archivo o con csv.reader:\n\nimport csv\nwith open(ruta, "r", encoding="utf-8") as archivo:\n    lector = csv.reader(archivo)\n    encabezado = next(lector, None)\n    for fila in lector:\n        # procesas la fila aca\n\ncon eso ocupas O(1) de memoria por linea y los correctores quedan chochos',
        now() - interval '2 days' + interval '15 minutes'
    ) RETURNING id INTO c_id;
    INSERT INTO comment_ratings (comment_id, user_id, vote_type) SELECT c_id, id, 'LIKE' FROM users WHERE id <> u22 ORDER BY id LIMIT 29;

    INSERT INTO comments (post_id, author_id, body, created_at) VALUES (
        p_id, u9,
        'tampoco uses variables globales ni pongas `except:` vacio sin especificar `except IOError:` o `except ValueError:` que tambien es motivo de desaprobacion automatica en la rubrica!',
        now() - interval '1 day'
    ) RETURNING id INTO c_id;
    INSERT INTO comment_ratings (comment_id, user_id, vote_type) SELECT c_id, id, 'LIKE' FROM users WHERE id <> u9 ORDER BY id LIMIT 11;

    -- ========================================================================
    -- POST 35: TB021 · Foro General · Fundamentos de Programación (Material)
    -- ========================================================================
    INSERT INTO posts (author_id, type, subject_code, professorship_id, topic_id, title, body, material_kind, created_at)
    VALUES (
        u14, 'MATERIAL', 'TB021',
        (SELECT id FROM professorships WHERE subject_code = 'TB021' AND name = 'Foro General · Fundamentos de Programación'),
        (SELECT id FROM topics WHERE subject_code = 'TB021' AND name = 'General'),
        'Compilado de 15 parcialitos resueltos (1er, 2do y 3er parcialito) + Checklist de buenas practicas',
        E'les dejo un drive con 5 modelos resueltos de cada uno de los 3 parcialitos (secuencias/cadenas, diccionarios/archivos, y objetos/pilas/colas/recursion) y una hojita con los errores de estilo por los que suelen bajar puntos en las entregas.',
        'EJERCICIO_RESUELTO', now() - interval '6 days'
    ) RETURNING id INTO p_id;
    INSERT INTO post_links (post_id, url) VALUES (p_id, 'https://drive.google.com/drive/folders/1fundamentosParcialitosResueltosFiuba');
    INSERT INTO material_ratings (post_id, user_id, vote_type) SELECT p_id, id, 'LIKE' FROM users WHERE id <> u14 ORDER BY id LIMIT 38;

    INSERT INTO comments (post_id, author_id, body, created_at) VALUES (
        p_id, u20,
        'gracias sol!! los de recursion con listas enlazadas del 3er parcialito estan explicados re claros',
        now() - interval '4 days'
    ) RETURNING id INTO c_id;
    INSERT INTO comment_ratings (comment_id, user_id, vote_type) SELECT c_id, id, 'LIKE' FROM users WHERE id <> u20 ORDER BY id LIMIT 7;

    -- ========================================================================
    -- POST 36: TB026 · Cátedra Deymonnaz (Programación Concurrente) - Actores / Akka
    -- ========================================================================
    INSERT INTO posts (author_id, type, subject_code, professorship_id, topic_id, title, body, material_kind, created_at)
    VALUES (
        u35, 'QUESTION', 'TB026',
        (SELECT id FROM professorships WHERE subject_code = 'TB026' AND name = 'Cátedra Deymonnaz'),
        (SELECT id FROM topics WHERE subject_code = 'TB026' AND name = 'Modelos de Concurrencia en Rust'),
        'en el modelo de Actores (Actix) se puede bloquear adentro de un handler esperando un socket o rompe todo?',
        E'buenas! estamos diseñando el TP grupal con actores en Rust (Actix) y tenemos una duda de arquitectura.\nsi un actor tiene que leer de un TcpStream, podemos hacer el read bloqueante adentro del handler de un mensaje o como varios actores corren sobre el mismo runtime async de Tokio bloqueamos el hilo del executor y frenamos a los demas actores??',
        NULL, now() - interval '3 days'
    ) RETURNING id INTO p_id;
    INSERT INTO material_ratings (post_id, user_id, vote_type) SELECT p_id, id, 'LIKE' FROM users WHERE id <> u35 ORDER BY id LIMIT 19;

    INSERT INTO comments (post_id, author_id, body, created_at) VALUES (
        p_id, u38,
        E'jamas hagas I/O bloqueante directo adentro del `handle()` de un actor en Actix! como decis vos, los actores se multiplexan cooperativamente sobre los worker threads del runtime de Tokio (Arbiter). si un actor clava un `stream.read()` bloqueante, duerme al hilo del sistema operativo y congela a todos los otros actores que cayeron en ese mismo Arbiter.\nlo que tenes que hacer es usar `tokio::net::TcpStream` (asincrono), dividirlo en `ReadHalf` y `WriteHalf` con `tokio::io::split`, envolver el `ReadHalf` en un `FramedRead` con `LinesCodec` y registrarlo en el actor con `ctx.add_stream(...)` implementando `StreamHandler`. asi cada linea que llega por red le entra al actor como un mensaje comun sin bloquear nada!',
        now() - interval '3 days' + interval '50 minutes'
    ) RETURNING id INTO c_id;
    INSERT INTO comment_ratings (comment_id, user_id, vote_type) SELECT c_id, id, 'LIKE' FROM users WHERE id <> u38 ORDER BY id LIMIT 23;

    INSERT INTO comments (post_id, author_id, body, created_at) VALUES (
        p_id, u37,
        'y en el informe del TP pongan el diagrama de secuencia de como el StreamHandler le manda mensajes al actor y como el WriteHalf se envuelve en un ActorFuture o tarea async, ariel siempre mira eso primero en la defensa',
        now() - interval '2 days'
    ) RETURNING id INTO c_id;
    INSERT INTO comment_ratings (comment_id, user_id, vote_type) SELECT c_id, id, 'LIKE' FROM users WHERE id <> u37 ORDER BY id LIMIT 9;

    -- ========================================================================
    -- POST 37: CB051 · Cátedra Re / Otero (Modelación Numérica) - Estabilidad RK4
    -- ========================================================================
    INSERT INTO posts (author_id, type, subject_code, professorship_id, topic_id, title, body, material_kind, created_at)
    VALUES (
        u27, 'QUESTION', 'CB051',
        (SELECT id FROM professorships WHERE subject_code = 'CB051' AND name = 'Cátedra Re / Otero'),
        (SELECT id FROM topics WHERE subject_code = 'CB051' AND name = 'General'),
        'cuando una EDO es stiff (rigida) por que conviene Euler implicito en vez de Runge-Kutta de orden 4?',
        E'buenas! en la practica vimos un sistema masa-resorte-amortiguador con dos constantes de tiempo muy distintas (lambda_1 = -1 y lambda_2 = -10000).\nsi Runge-Kutta 4 tiene error de truncamiento O(h^4) que es muchisimo mas preciso que Euler implicito O(h), por que en el laboratorio con RK4 se iba al infinito a menos que pusieramos un paso h = 0.0001 minúsculo y con Euler implicito andaba bien con h = 0.1??',
        NULL, now() - interval '4 days'
    ) RETURNING id INTO p_id;
    INSERT INTO material_ratings (post_id, user_id, vote_type) SELECT p_id, id, 'LIKE' FROM users WHERE id <> u27 ORDER BY id LIMIT 18;

    INSERT INTO comments (post_id, author_id, body, created_at) VALUES (
        p_id, u33,
        E'porque el problema en los sistemas rigidos (stiff) no es la precision sino la ESTABILIDAD ABSOLUTA!\nla componente rapida e^(-10000*t) desaparece fisicamente casi al instante (en t = 0.001 ya vale 0), asi que no necesitas paso chico para dibujarla bien. pero en cualquier metodo EXPLICITO (Euler explicito, RK2, RK4), la region de estabilidad es acotada: para que el termino rapido no explote numericamente necesitas que |h * lambda_max| < C (en RK4 es ~2.78), lo que te obliga a usar h < 2.78 / 10000 = 0.000278 durante toda la simulacion!\nen cambio Euler implicito o Crank-Nicolson son A-estables (su region de estabilidad abarca todo el semiplano izquierdo Re(h*lambda) < 0), asi que podes elegir h segun la escala lenta (lambda_1 = -1) sin que explote nunca',
        now() - interval '4 days' + interval '1 hour'
    ) RETURNING id INTO c_id;
    INSERT INTO comment_ratings (comment_id, user_id, vote_type) SELECT c_id, id, 'LIKE' FROM users WHERE id <> u33 ORDER BY id LIMIT 21;

    -- ========================================================================
    -- POST 38: TC017 · Cátedra Fontela (Gestión) - Estimación Planning Poker
    -- ========================================================================
    INSERT INTO posts (author_id, type, subject_code, professorship_id, topic_id, title, body, material_kind, created_at)
    VALUES (
        u25, 'QUESTION', 'TC017',
        (SELECT id FROM professorships WHERE subject_code = 'TC017' AND name = 'Cátedra Fontela'),
        (SELECT id FROM topics WHERE subject_code = 'TC017' AND name = 'Metodologías Ágiles'),
        'en Planning Poker si un dev tira 3 y otro tira 13 se promedia a 8 o como se destraba?',
        E'buenas! en un multiple choice de parcial viejo de fontela plantean que durante la estimacion con Planning Poker de una historia de usuario, cuatro integrantes tiran 5, 5, 3 y 13.\nuna de las opciones dice "se asigna el promedio redondeado al numero de la serie de Fibonacci mas cercano (8) para agilizar la ceremonia". esa es la trampa no??',
        NULL, now() - interval '3 days'
    ) RETURNING id INTO p_id;
    INSERT INTO material_ratings (post_id, user_id, vote_type) SELECT p_id, id, 'LIKE' FROM users WHERE id <> u25 ORDER BY id LIMIT 16;

    INSERT INTO comments (post_id, author_id, body, created_at) VALUES (
        p_id, u23,
        E'trampisima mortal jajaja! en Planning Poker JAMAS se promedia.\njustamente el valor de la tecnica es exponer supuestos ocultos: cuando hay tanta dispersion (un 3 y un 13), hablan brevemente los dos extremos (el que puso 3 explica por que la ve tan simple y el que puso 13 explica que complejidad o dependencia vio que el resto no tuvo en cuenta) y se vuelve a votar hasta converger por consenso.',
        now() - interval '3 days' + interval '20 minutes'
    ) RETURNING id INTO c_id;
    INSERT INTO comment_ratings (comment_id, user_id, vote_type) SELECT c_id, id, 'LIKE' FROM users WHERE id <> u23 ORDER BY id LIMIT 19;

    -- ========================================================================
    -- POST 39: CB024 · Cátedra Sorichetti (Física para Informática) - Gauss eléctrico
    -- ========================================================================
    INSERT INTO posts (author_id, type, subject_code, professorship_id, topic_id, title, body, material_kind, created_at)
    VALUES (
        u36, 'QUESTION', 'CB024',
        (SELECT id FROM professorships WHERE subject_code = 'CB024' AND name = 'Cátedra Sorichetti'),
        (SELECT id FROM topics WHERE subject_code = 'CB024' AND name = 'General'),
        'campo electrico adentro de la carne de un conductor cilindrico hueco con una carga lineal en el eje',
        E'buenas! en el ej 8 de electroestatica tenemos un alambre infinito con densidad lambda positiva en el eje y rodeandolo un cascaron cilindrico conductor descargado de radio interior a y exterior b.\nentiendo que adentro de la carne del conductor (a < r < b) el campo E vale 0 porque esta en equilibrio electrostatico, pero cuando me piden las densidades superficiales inducidas sigma_a y sigma_b me mareo con los signos y las superficies gaussianas. alguien me tira un centro?',
        NULL, now() - interval '4 days'
    ) RETURNING id INTO p_id;
    INSERT INTO material_ratings (post_id, user_id, vote_type) SELECT p_id, id, 'LIKE' FROM users WHERE id <> u36 ORDER BY id LIMIT 15;

    INSERT INTO comments (post_id, author_id, body, created_at) VALUES (
        p_id, u16,
        E'tomate un cilindro gaussiano de radio r metido adentro del metal (con a < r < b) y largo L.\ncomo en el metal E = 0, el flujo por esa gaussiana es 0 -> por Ley de Gauss la carga neta encerrada adentro de r tiene que ser 0!\nadentro de esa gaussiana tenes el alambre central (carga +lambda * L) y la pared interna de radio a del conductor (carga Q_int = sigma_a * 2 * pi * a * L).\npara que sumen 0: Q_int = -lambda * L  =>  sigma_a = -lambda / (2 * pi * a).\ny como el cascaron conductor estaba originalmente descargado (Q_total_conductor = 0), la carga +lambda * L que falto adentro se tuvo que ir a la superficie externa de radio b: sigma_b = +lambda / (2 * pi * b)',
        now() - interval '4 days' + interval '45 minutes'
    ) RETURNING id INTO c_id;
    INSERT INTO comment_ratings (comment_id, user_id, vote_type) SELECT c_id, id, 'LIKE' FROM users WHERE id <> u16 ORDER BY id LIMIT 18;

    -- ========================================================================
    -- POST 40: TB023 · Cátedra Volpi (Organización del Computador) - Caché
    -- ========================================================================
    INSERT INTO posts (author_id, type, subject_code, professorship_id, topic_id, title, body, material_kind, created_at)
    VALUES (
        u36, 'MATERIAL', 'TB023',
        (SELECT id FROM professorships WHERE subject_code = 'TB023' AND name = 'Cátedra Volpi'),
        (SELECT id FROM topics WHERE subject_code = 'TB023' AND name = 'General'),
        'Ejercicios resueltos de Memoria Cache (correspondencia directa, asociativa por conjuntos, Write-Back vs Write-Through)',
        E'les paso un pdf con 10 ejercicios de parcial de cache y pipeline de 5 etapas con forwarding y deteccion de riesgos (hazards de datos y saltos).\nexplica como calcular los bits de Tag, Index (Set) y Byte Offset y cuantos bits totales de SRAM lleva la cache contando valid bit, dirty bit y LRU.',
        'EJERCICIO_RESUELTO', now() - interval '5 days'
    ) RETURNING id INTO p_id;
    INSERT INTO post_links (post_id, url) VALUES (p_id, 'https://drive.google.com/file/d/1orgaVolpiCachePipelineResueltos/view');
    INSERT INTO material_ratings (post_id, user_id, vote_type) SELECT p_id, id, 'LIKE' FROM users WHERE id <> u36 ORDER BY id LIMIT 32;

    INSERT INTO comments (post_id, author_id, body, created_at) VALUES (
        p_id, u17,
        'buenisimo agustin! ojo siempre en los de volpi cuando preguntan "tamaño total en bits de la cache" que no hay que multiplicar los bits de datos solos sino (1 bit valido + 1 bit dirty si es write-back + bits de tag + bits del bloque de datos) * cantidad de lineas',
        now() - interval '4 days'
    ) RETURNING id INTO c_id;
    INSERT INTO comment_ratings (comment_id, user_id, vote_type) SELECT c_id, id, 'LIKE' FROM users WHERE id <> u17 ORDER BY id LIMIT 11;

    -- ========================================================================
    -- POST 41: TB025 · Cátedra Sánchez (Paradigmas) - Polimorfismo vs IFs en OOP
    -- ========================================================================
    INSERT INTO posts (author_id, type, subject_code, professorship_id, topic_id, title, body, material_kind, created_at)
    VALUES (
        u29, 'MATERIAL', 'TB025',
        (SELECT id FROM professorships WHERE subject_code = 'TB025' AND name = 'Cátedra Sánchez'),
        (SELECT id FROM topics WHERE subject_code = 'TB025' AND name = 'General'),
        'Guia de Diseño Orientado a Objetos sin IFs (Double Dispatch, State, Strategy, Tell Dont Ask) + TP de ejemplo',
        E'arme una guia con ejemplos en Java y Ruby de como eliminar los `if (objeto.getTipo() == ...)` o `instanceof` usando polimorfismo y Double Dispatch (como en el clasico ejercicio de Piedra Papel o Tijera o colisiones entre figuras) para que no les reboten la entrega de objetos.',
        'APUNTE', now() - interval '6 days'
    ) RETURNING id INTO p_id;
    INSERT INTO post_links (post_id, url) VALUES (p_id, 'https://github.com/mnaftali-fiuba/paradigmas-oop-double-dispatch');
    INSERT INTO material_ratings (post_id, user_id, vote_type) SELECT p_id, id, 'LIKE' FROM users WHERE id <> u29 ORDER BY id LIMIT 30;

    INSERT INTO comments (post_id, author_id, body, created_at) VALUES (
        p_id, u30,
        'el ejemplo de Double Dispatch para sumar Monedas de distinta divisa sin preguntar con if que moneda es cada una me destrabo el TP1 entero. gracias maia!!',
        now() - interval '5 days'
    ) RETURNING id INTO c_id;
    INSERT INTO comment_ratings (comment_id, user_id, vote_type) SELECT c_id, id, 'LIKE' FROM users WHERE id <> u30 ORDER BY id LIMIT 9;

    -- ========================================================================
    -- POST 42: TA048 · Cátedra Álvarez Hamelin (Redes) - Subnetting VLSM y BGP/OSPF
    -- ========================================================================
    INSERT INTO posts (author_id, type, subject_code, professorship_id, topic_id, title, body, material_kind, created_at)
    VALUES (
        u37, 'QUESTION', 'TA048',
        (SELECT id FROM professorships WHERE subject_code = 'TA048' AND name = 'Cátedra Álvarez Hamelin'),
        (SELECT id FROM topics WHERE subject_code = 'TA048' AND name = 'Capa de Transporte (TCP / UDP) y Ruteo IP'),
        'al armar subredes con VLSM conviene ordenar las subredes de mayor a menor cantidad de hosts siempre?',
        E'buenas! practicando ejercicios de parcial de asignacion de direcciones IPv4 con mascara variable (VLSM) a partir de un bloque /20, me paso que si asigno primero la subred chiquita de un enlace punto a punto (/30) despues no me quedan bloques contiguos alineados para la subred de 500 hosts (/23). hay que ordenarlas siempre de la mas grande a la mas chica antes de arrancar??',
        NULL, now() - interval '2 days'
    ) RETURNING id INTO p_id;
    INSERT INTO material_ratings (post_id, user_id, vote_type) SELECT p_id, id, 'LIKE' FROM users WHERE id <> u37 ORDER BY id LIMIT 15;

    INSERT INTO comments (post_id, author_id, body, created_at) VALUES (
        p_id, u11,
        E'sii regla numero 1 de VLSM: ordena SIEMPRE las redes de mayor a menor cantidad de hosts (sin olvidarte de sumar +2 a los hosts pedidos por direccion de red y broadcast!).\nporque un bloque /23 solo puede empezar en multiplos de 512 direcciones (dos octetos), mientras que un /30 puede empezar en cualquier multiplo de 4. si pones de mayor a menor te quedan todas alineadas una atras de la otra sin dejar huecos desperdiciados',
        now() - interval '2 days' + interval '30 minutes'
    ) RETURNING id INTO c_id;
    INSERT INTO comment_ratings (comment_id, user_id, vote_type) SELECT c_id, id, 'LIKE' FROM users WHERE id <> u11 ORDER BY id LIMIT 18;

    -- ========================================================================
    -- POST 43: TA046 · Cátedra Villagra (Ingeniería de Software I) - Casos de Uso
    -- ========================================================================
    INSERT INTO posts (author_id, type, subject_code, professorship_id, topic_id, title, body, material_kind, created_at)
    VALUES (
        u24, 'MATERIAL', 'TA046',
        (SELECT id FROM professorships WHERE subject_code = 'TA046' AND name = 'Cátedra Villagra'),
        (SELECT id FROM topics WHERE subject_code = 'TA046' AND name = 'Análisis Orientado a Objetos y UML'),
        'Diferencia entre <<include>> y <<extend>> en Casos de Uso + Plantilla de especificacion detallada',
        E'como todos los cuatris se arma debate con las flechas de include y extend en el diagrama de casos de uso, les dejo el apunte con ejemplos corregidos por sergio villagra y tomas bruno:\n- hacia donde apunta la flecha en cada uno (en include apunta al caso incluido; en extend apunta desde la extension hacia el caso base!).\n- como redactar los cursos normales y alternativos sin meter detalles de interfaz grafica ("el usuario hace click en el boton azul" -> MAL, va "el actor solicita confirmar la reserva").',
        'RESUMEN', now() - interval '5 days'
    ) RETURNING id INTO p_id;
    INSERT INTO post_links (post_id, url) VALUES (p_id, 'https://drive.google.com/file/d/1ingSoft1VillagraCasosDeUsoUML/view');
    INSERT INTO material_ratings (post_id, user_id, vote_type) SELECT p_id, id, 'LIKE' FROM users WHERE id <> u24 ORDER BY id LIMIT 27;

    INSERT INTO comments (post_id, author_id, body, created_at) VALUES (
        p_id, u12,
        'jajaja nosotros habiamos puesto "el usuario selecciona del dropdown" en el curso normal y nos tacharon toda la hoja en la preentrega. leanse este pdf antes de entregar!',
        now() - interval '4 days'
    ) RETURNING id INTO c_id;
    INSERT INTO comment_ratings (comment_id, user_id, vote_type) SELECT c_id, id, 'LIKE' FROM users WHERE id <> u12 ORDER BY id LIMIT 8;

    -- ========================================================================
    -- POST 44: TA047 · Cátedra Martinelli (Ciencia de Datos) - PCA y estandarización
    -- ========================================================================
    INSERT INTO posts (author_id, type, subject_code, professorship_id, topic_id, title, body, material_kind, created_at)
    VALUES (
        u32, 'QUESTION', 'TA047',
        (SELECT id FROM professorships WHERE subject_code = 'TA047' AND name = 'Cátedra Martinelli'),
        (SELECT id FROM topics WHERE subject_code = 'TA047' AND name = 'Validación Cruzada, Feature Engineering y Modelos de Ensamble'),
        'por que la primera componente principal de PCA me queda 99.9% alineada con una sola columna del dataset?',
        E'estoy corriendo PCA en el TP1 para graficar el dataset en 2D y cuando miro `pca.explained_variance_ratio_` me dice que la PC1 sola explica el 99.8% de la varianza, y cuando miro los loadings es basicamente la columna `salario_anual_pesos` y le da peso 0 a `edad` y `antiguedad_anios`.\nes normal eso o hice algo mal??',
        NULL, now() - interval '3 days'
    ) RETURNING id INTO p_id;
    INSERT INTO material_ratings (post_id, user_id, vote_type) SELECT p_id, id, 'LIKE' FROM users WHERE id <> u32 ORDER BY id LIMIT 20;

    INSERT INTO comments (post_id, author_id, body, created_at) VALUES (
        p_id, u4,
        E'te olvidaste de escalar las variables con `StandardScaler` antes de aplicar PCA!!\ncomo PCA busca las direcciones de maxima varianza y la varianza depende de las unidades al cuadrado, una columna en millones de pesos tiene una varianza del orden de 10^12 mientras que la edad en años tiene varianza ~100. si no llevas todas las columnas a media 0 y desvio 1 antes, la PC1 apunta directo a la variable con los numeros mas grandes.\nmetele `StandardScaler()` antes del `PCA(n_components=2)` y vas a ver como se reparte bien la varianza explicada',
        now() - interval '3 days' + interval '25 minutes'
    ) RETURNING id INTO c_id;
    INSERT INTO comment_ratings (comment_id, user_id, vote_type) SELECT c_id, id, 'LIKE' FROM users WHERE id <> u4 ORDER BY id LIMIT 24;

    -- ========================================================================
    -- POST 45..48: Poblar también los 4 foros iniciales de V2 (TEST-*) por si se abren
    -- ========================================================================
    IF EXISTS (SELECT 1 FROM professorships WHERE subject_code = 'TEST-ALGO') THEN
        INSERT INTO posts (author_id, type, subject_code, professorship_id, topic_id, title, body, material_kind, created_at)
        VALUES (
            u19, 'QUESTION', 'TEST-ALGO',
            (SELECT id FROM professorships WHERE subject_code = 'TEST-ALGO' LIMIT 1),
            (SELECT id FROM topics WHERE subject_code = 'TEST-ALGO' AND name = 'Recursión' LIMIT 1),
            'como plantear la condicion de corte en recursion cuando buscas en un vector partido al medio?',
            E'buenas! estoy practicando ejercicios de division y conquista para el parcialito y siempre me confundo si la condicion base del caso recursivo cuando recibo `(arr, inicio, fin)` es `if inicio > fin` o `if inicio >= fin`. depende del problema o hay una regla general?',
            NULL, now() - interval '3 days'
        ) RETURNING id INTO p_id;
        INSERT INTO material_ratings (post_id, user_id, vote_type) SELECT p_id, id, 'LIKE' FROM users WHERE id <> u19 ORDER BY id LIMIT 14;
        INSERT INTO comments (post_id, author_id, body, created_at) VALUES (
            p_id, u2,
            'depende de si el subarreglo de 1 solo elemento (`inicio == fin`) ya es un caso base trivial (como en MergeSort, donde 1 elemento ya esta ordenado y cortas con `inicio >= fin`) o si tambien tenes que inspeccionar ese unico elemento antes de cortar (como en busqueda binaria, donde si `inicio == fin` todavia tenes que ver si `arr[medio] == buscado`, entonces cortas con `inicio > fin` cuando el rango queda vacio)!',
            now() - interval '3 days' + interval '30 minutes'
        ) RETURNING id INTO c_id;
        INSERT INTO comment_ratings (comment_id, user_id, vote_type) SELECT c_id, id, 'LIKE' FROM users WHERE id <> u2 ORDER BY id LIMIT 17;
    END IF;

    IF EXISTS (SELECT 1 FROM professorships WHERE subject_code = 'TEST-BDD') THEN
        INSERT INTO posts (author_id, type, subject_code, professorship_id, topic_id, title, body, material_kind, created_at)
        VALUES (
            u25, 'QUESTION', 'TEST-BDD',
            (SELECT id FROM professorships WHERE subject_code = 'TEST-BDD' LIMIT 1),
            (SELECT id FROM topics WHERE subject_code = 'TEST-BDD' AND name = 'SQL' LIMIT 1),
            'diferencia entre poner una condicion en el ON de un LEFT JOIN vs ponerla en el WHERE',
            E'hola! en una consulta de la guia tenia que listar todos los clientes y cuanto gastaron en 2026 (y si no compraron nada en 2026 que aparezcan con 0).\nhice `LEFT JOIN facturas f ON f.cliente_id = c.id WHERE EXTRACT(YEAR FROM f.fecha) = 2026` y me desaparecieron todos los clientes sin compras!! por que se rompe el left join?',
            NULL, now() - interval '4 days'
        ) RETURNING id INTO p_id;
        INSERT INTO material_ratings (post_id, user_id, vote_type) SELECT p_id, id, 'LIKE' FROM users WHERE id <> u25 ORDER BY id LIMIT 19;
        INSERT INTO comments (post_id, author_id, body, created_at) VALUES (
            p_id, u26,
            'porque para los clientes que no tienen facturas, el LEFT JOIN te rellena `f.fecha` con `NULL`, y cuando despues pasa el `WHERE EXTRACT(YEAR FROM f.fecha) = 2026` te filtra todos los NULL y transforma tu LEFT JOIN en un INNER JOIN sin querer! mete la condicion `AND EXTRACT(YEAR FROM f.fecha) = 2026` adentro de la clausula `ON` del LEFT JOIN y ahi te conserva a todos los clientes con NULL en la derecha',
            now() - interval '4 days' + interval '20 minutes'
        ) RETURNING id INTO c_id;
        INSERT INTO comment_ratings (comment_id, user_id, vote_type) SELECT c_id, id, 'LIKE' FROM users WHERE id <> u26 ORDER BY id LIMIT 22;
    END IF;

    IF EXISTS (SELECT 1 FROM professorships WHERE subject_code = 'TEST-ARQ') THEN
        INSERT INTO posts (author_id, type, subject_code, professorship_id, topic_id, title, body, material_kind, created_at)
        VALUES (
            u36, 'QUESTION', 'TEST-ARQ',
            (SELECT id FROM professorships WHERE subject_code = 'TEST-ARQ' LIMIT 1),
            (SELECT id FROM topics WHERE subject_code = 'TEST-ARQ' AND name = 'Procesadores' LIMIT 1),
            'cuantos ciclos de stall mete un load-use hazard aunque tengamos unidad de forwarding completa?',
            E'buenas! si tengo un `lw x1, 0(x2)` seguido inmediatamente de un `add x3, x1, x4` en el pipeline clasico de 5 etapas con cortocircuitos (forwarding), igual se pierde 1 ciclo de burbuja (stall) o con forwarding de MEM a EX safa sin stalls??',
            NULL, now() - interval '3 days'
        ) RETURNING id INTO p_id;
        INSERT INTO material_ratings (post_id, user_id, vote_type) SELECT p_id, id, 'LIKE' FROM users WHERE id <> u36 ORDER BY id LIMIT 15;
        INSERT INTO comments (post_id, author_id, body, created_at) VALUES (
            p_id, u17,
            'se come 1 ciclo de stall si o si! porque el dato leido de memoria por el `lw` recien esta disponible al FINAL de la etapa MEM (en el registro MEM/WB), mientras que el `add` que viene pegado atras lo necesita al PRINCIPIO de su etapa EX (que ocurre en el mismo ciclo de clock que MEM del lw). como no podes viajar atras en el tiempo, la Hazard Detection Unit mete 1 burbuja (NOP) y recien ahi hace forwarding de MEM/WB a la entrada de la ALU en EX',
            now() - interval '3 days' + interval '35 minutes'
        ) RETURNING id INTO c_id;
        INSERT INTO comment_ratings (comment_id, user_id, vote_type) SELECT c_id, id, 'LIKE' FROM users WHERE id <> u17 ORDER BY id LIMIT 19;
    END IF;

    IF EXISTS (SELECT 1 FROM professorships WHERE subject_code = 'TEST-GEST') THEN
        INSERT INTO posts (author_id, type, subject_code, professorship_id, topic_id, title, body, material_kind, created_at)
        VALUES (
            u23, 'QUESTION', 'TEST-GEST',
            (SELECT id FROM professorships WHERE subject_code = 'TEST-GEST' LIMIT 1),
            (SELECT id FROM topics WHERE subject_code = 'TEST-GEST' AND name = 'Requerimientos' LIMIT 1),
            'diferencia entre criterio de aceptacion y Definition of Done (DoD) para el parcial',
            E'hola! siempre me confundo cuando nos hacen clasificar items entre Criterios de Aceptacion de una User Story y la Definition of Done general del equipo. por ejemplo "los tests de integracion pasan en el pipeline de CI y no hay deuda tecnica critica" donde va?',
            NULL, now() - interval '2 days'
        ) RETURNING id INTO p_id;
        INSERT INTO material_ratings (post_id, user_id, vote_type) SELECT p_id, id, 'LIKE' FROM users WHERE id <> u23 ORDER BY id LIMIT 13;
        INSERT INTO comments (post_id, author_id, body, created_at) VALUES (
            p_id, u18,
            'ese va en la Definition of Done (DoD)! pensalo asi: la DoD es una lista transversal de calidad que aplica a TODAS las historias del backlog por igual (tests pasando, code review aprobado, deployado en staging, documentacion de API actualizada). en cambio los Criterios de Aceptacion son especificos del comportamiento funcional de ESA historia en particular (ej: "si el usuario intenta comentar vacio devuelve 400")',
            now() - interval '2 days' + interval '25 minutes'
        ) RETURNING id INTO c_id;
        INSERT INTO comment_ratings (comment_id, user_id, vote_type) SELECT c_id, id, 'LIKE' FROM users WHERE id <> u18 ORDER BY id LIMIT 16;
    END IF;

END $$;
-- Elimina las materias de foro de prueba (TEST-*) creadas en V2: los foros ahora se generan
-- a partir de las materias reales del plan (ForumCatalogSeed).
-- Las publicaciones se borran primero porque su FK a cátedras/temas no es en cascada;
-- comentarios, votos, links y notificaciones caen en cascada con cada publicación.
DELETE FROM posts WHERE subject_code LIKE 'TEST-%';

-- Cátedras, docentes, temas y mapeos de códigos caen en cascada con la materia.
DELETE FROM forum_subjects WHERE code LIKE 'TEST-%';
ALTER TABLE posts ADD COLUMN outdated BOOLEAN NOT NULL DEFAULT FALSE;
-- Agrega la tabla post_files para almacenar los metadatos de los archivos y documentos subidos al foro.
-- Los archivos físicos se almacenan de forma desacoplada en el servicio de Object Storage (MinIO / S3), mientras que esta tabla conserva la ruta interna
-- La eliminación de un post borra automáticamente en cascada los
-- metadatos de sus adjuntos asociados.


CREATE TABLE post_files (
    id          BIGSERIAL PRIMARY KEY,
    post_id     BIGINT NOT NULL REFERENCES posts(id) ON DELETE CASCADE,
    file_name   VARCHAR(255) NOT NULL,           
    -- Key en MinIO (ej: "posts/105/a9f1-4b2c.webp")
    file_path   VARCHAR(500) NOT NULL,           
    -- Ej: "image/webp", "application/pdf"
    mime_type   VARCHAR(100) NOT NULL,           
    size_bytes  BIGINT NOT NULL,               
    created_at  TIMESTAMPTZ NOT NULL DEFAULT now()
);

-- Índice para optimizar la carga de adjuntos al listar o ver un post
CREATE INDEX idx_post_files_post_id ON post_files (post_id);-- V13: Tablas de conexiones, solicitudes, bloqueos y extensión de notificaciones

-- 1. Estado de cuenta de usuario
ALTER TABLE users ADD COLUMN IF NOT EXISTS account_status VARCHAR(20) NOT NULL DEFAULT 'ACTIVE'
    CHECK (account_status IN ('ACTIVE', 'SUSPENDED', 'DISABLED', 'DELETED'));

CREATE INDEX IF NOT EXISTS idx_users_account_status ON users (account_status);

-- 2. Solicitudes de conexión
CREATE TABLE IF NOT EXISTS connection_requests (
    id              BIGSERIAL PRIMARY KEY,
    from_user_id    BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    to_user_id      BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    status          VARCHAR(20) NOT NULL DEFAULT 'PENDING'
                        CHECK (status IN ('PENDING', 'ACCEPTED', 'REJECTED', 'CANCELLED')),
    created_at      TIMESTAMPTZ NOT NULL DEFAULT now(),
    resolved_at     TIMESTAMPTZ,
    CONSTRAINT connection_requests_no_self CHECK (from_user_id <> to_user_id)
);

-- Índice único parcial para solicitudes pendientes (una por par ordenado)
CREATE UNIQUE INDEX IF NOT EXISTS uq_conn_req_pending_pair
    ON connection_requests (LEAST(from_user_id, to_user_id), GREATEST(from_user_id, to_user_id))
    WHERE status = 'PENDING';

-- Índice para detectar solicitud inversa pendiente
CREATE INDEX IF NOT EXISTS idx_conn_req_inverse_lookup
    ON connection_requests (to_user_id, from_user_id, status)
    WHERE status = 'PENDING';

-- Índices para listados
CREATE INDEX IF NOT EXISTS idx_conn_req_from_user ON connection_requests (from_user_id, created_at DESC);
CREATE INDEX IF NOT EXISTS idx_conn_req_to_user ON connection_requests (to_user_id, created_at DESC);

-- 3. Conexiones establecidas (par único sin importar orden)
CREATE TABLE IF NOT EXISTS user_connections (
    id              BIGSERIAL PRIMARY KEY,
    user_a_id       BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    user_b_id       BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT user_connections_no_self CHECK (user_a_id <> user_b_id)
);

-- Índice único para par de usuarios (ordenado)
CREATE UNIQUE INDEX IF NOT EXISTS uq_user_connections_pair
    ON user_connections (LEAST(user_a_id, user_b_id), GREATEST(user_a_id, user_b_id));

CREATE INDEX IF NOT EXISTS idx_user_conn_user_a ON user_connections (user_a_id);
CREATE INDEX IF NOT EXISTS idx_user_conn_user_b ON user_connections (user_b_id);

-- 4. Bloqueos entre usuarios
CREATE TABLE IF NOT EXISTS user_blocks (
    id              BIGSERIAL PRIMARY KEY,
    blocker_id      BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    blocked_id      BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT user_blocks_no_self CHECK (blocker_id <> blocked_id),
    CONSTRAINT user_blocks_unique UNIQUE (blocker_id, blocked_id)
);

CREATE INDEX IF NOT EXISTS idx_user_blocks_blocker ON user_blocks (blocker_id);
CREATE INDEX IF NOT EXISTS idx_user_blocks_blocked ON user_blocks (blocked_id);

-- 5. Extender tipos de notificación
ALTER TABLE notifications DROP CONSTRAINT IF EXISTS notifications_type_check;
ALTER TABLE notifications ADD CONSTRAINT notifications_type_check
    CHECK (type IN ('POST_COMMENTED', 'CONNECTION_REQUEST', 'CONNECTION_ACCEPTED', 'CONNECTION_REJECTED'));

-- Para notificaciones de conexión: post_id y comment_id pueden ser NULL
ALTER TABLE notifications ALTER COLUMN post_id DROP NOT NULL;
ALTER TABLE notifications ALTER COLUMN comment_id DROP NOT NULL;

-- 6. Tabla de cooldowns tras rechazo (para política de espera configurable)
CREATE TABLE IF NOT EXISTS connection_rejection_cooldowns (
    id              BIGSERIAL PRIMARY KEY,
    requester_id    BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    target_id       BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    rejected_at     TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT connection_cooldown_unique UNIQUE (requester_id, target_id)
);

CREATE INDEX IF NOT EXISTS idx_conn_cooldown_requester ON connection_rejection_cooldowns (requester_id);-- V14: Tabla unificada de valoraciones (LIKE/DISLIKE) para contenido polimórfico

-- 1. Tabla de tipos de contenido valorables (configurable)
CREATE TABLE IF NOT EXISTS rateable_content_types (
    content_type    VARCHAR(30) PRIMARY KEY,
    description     VARCHAR(100) NOT NULL,
    enabled         BOOLEAN NOT NULL DEFAULT TRUE
);

INSERT INTO rateable_content_types (content_type, description, enabled) VALUES
    ('POST_QUESTION', 'Consultas en foros', TRUE),
    ('POST_MATERIAL', 'Materiales de estudio en foros', TRUE),
    ('COMMENT', 'Comentarios en posts de foros', TRUE),
    ('SECTION_REVIEW', 'Reseñas de comisiones', TRUE)
ON CONFLICT (content_type) DO NOTHING;

-- 2. Tabla unificada de valoraciones
CREATE TABLE IF NOT EXISTS content_ratings (
    id              BIGSERIAL PRIMARY KEY,
    content_type    VARCHAR(30) NOT NULL REFERENCES rateable_content_types(content_type),
    content_id      BIGINT NOT NULL,
    user_id         BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    vote_type       VARCHAR(10) NOT NULL CHECK (vote_type IN ('LIKE', 'DISLIKE')),
    created_at      TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT content_ratings_unique_active UNIQUE (content_type, content_id, user_id)
);

-- Índices para consultas de agregados y listados
CREATE INDEX IF NOT EXISTS idx_content_ratings_content ON content_ratings (content_type, content_id);
CREATE INDEX IF NOT EXISTS idx_content_ratings_user ON content_ratings (user_id, created_at DESC);
CREATE INDEX IF NOT EXISTS idx_content_ratings_aggregate
    ON content_ratings (content_type, content_id, vote_type)
    WHERE vote_type IN ('LIKE', 'DISLIKE');

-- 3. Migrar datos de material_ratings (posts tipo MATERIAL)
INSERT INTO content_ratings (content_type, content_id, user_id, vote_type, created_at)
SELECT 'POST_MATERIAL', mr.post_id, mr.user_id, mr.vote_type, mr.created_at
FROM material_ratings mr
JOIN posts p ON p.id = mr.post_id
WHERE p.type = 'MATERIAL'
ON CONFLICT (content_type, content_id, user_id) DO NOTHING;

-- 4. Migrar datos de material_ratings (posts tipo QUESTION - si existieran votos)
INSERT INTO content_ratings (content_type, content_id, user_id, vote_type, created_at)
SELECT 'POST_QUESTION', mr.post_id, mr.user_id, mr.vote_type, mr.created_at
FROM material_ratings mr
JOIN posts p ON p.id = mr.post_id
WHERE p.type = 'QUESTION'
ON CONFLICT (content_type, content_id, user_id) DO NOTHING;

-- 5. Migrar datos de comment_ratings
INSERT INTO content_ratings (content_type, content_id, user_id, vote_type, created_at)
SELECT 'COMMENT', cr.comment_id, cr.user_id, cr.vote_type, cr.created_at
FROM comment_ratings cr
ON CONFLICT (content_type, content_id, user_id) DO NOTHING;

-- 6. Migrar section_reviews como SECTION_REVIEW (solo si tienen rating > 3 = LIKE, <= 2 = DISLIKE)
-- NOTA: section_reviews usa escala 1-5, mapeamos: 4-5 = LIKE, 1-3 = DISLIKE (neutral=no voto)
INSERT INTO content_ratings (content_type, content_id, user_id, vote_type, created_at)
SELECT 'SECTION_REVIEW', sr.id, sr.author_id,
       CASE WHEN sr.rating >= 4 THEN 'LIKE' ELSE 'DISLIKE' END,
       sr.created_at
FROM section_reviews sr
WHERE sr.author_id IS NOT NULL
ON CONFLICT (content_type, content_id, user_id) DO NOTHING;

-- 7. Vistas para compatibilidad (opcional, para no romper código legacy inmediato)
-- Se mantienen las tablas originales material_ratings y comment_ratings por ahora
-- Se pueden deprecarlas en futura migración