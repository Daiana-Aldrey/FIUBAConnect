-- ============================================================================
-- FIUBAConnect — Esquema consolidado (squash del historial de migraciones)
-- ============================================================================
-- Reemplaza el historial completo de migraciones (V20261016120000 …
-- V20261028130000), que pasan a vivir solo en git. Contiene el estado FINAL de
-- las 33 tablas, sin ALTER intermedios, sin renombres y sin datos sembrados
-- (los datos de estructura están en V2__init_data.sql; el catálogo del Plan
-- 2023 lo carga AcademicCatalogSeed desde academic_catalog_2023.json).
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
