# Esquema de Base de Datos - fiubaConnect

> Fuente de verdad: migraciones Flyway en `backend/src/main/resources/db/migration/`
>
> El historial versionado está consolidado en `V1__init_schema.sql` (esquema,
> incluyendo Foros) y `V2__init_data.sql` (datos iniciales y ajustes del
> catálogo). Las bases existentes deben recrearse con `make reset` al migrar
> desde el historial incremental anterior.

## Convenciones
- **Nombres**: tablas/columnas en `snake_case`
- **IDs**: `BIGSERIAL` (PK)
- **Timestamps**: `TIMESTAMPTZ` con zona horaria UTC, `DEFAULT now()`
- **Claves foráneas**: `ON DELETE CASCADE` donde corresponde
- **Índices**: creados explícitamente en FKs y consultas frecuentes

---

## Tablas Principales

### 1. `users`
Usuarios autenticados vía Google OAuth2 (dominio `@fi.uba.ar`).

| Columna | Tipo | Constraints | Descripción |
|---------|------|-------------|-------------|
| `id` | `BIGSERIAL` | PK | Identificador interno |
| `google_id` | `VARCHAR(255)` | NOT NULL, UNIQUE | Claim `sub` de Google (inmutable) |
| `onboarding_completed` | `BOOLEAN` | NOT NULL DEFAULT FALSE | Flag de onboarding |
| `created_at` | `TIMESTAMPTZ` | NOT NULL DEFAULT now() | |
| `updated_at` | `TIMESTAMPTZ` | NOT NULL DEFAULT now() | |

---

### 2. `departments`
Departamentos académicos FIUBA (códigos SIU).

| Columna | Tipo | Constraints | Descripción |
|---------|------|-------------|-------------|
| `code` | `VARCHAR(2)` | PK | Código de 2 dígitos (ej: `75`) |
| `name` | `VARCHAR(100)` | NOT NULL | Nombre completo |

---

### 3. `careers`
Carreras de la facultad.

| Columna | Tipo | Constraints | Descripción |
|---------|------|-------------|-------------|
| `code` | `VARCHAR(3)` | PK | Código SIU de 3 dígitos (ej: `036`) |
| `name` | `VARCHAR(150)` | NOT NULL, UNIQUE | Nombre oficial |
| `department_code` | `VARCHAR(2)` | NOT NULL, FK → `departments(code)` | Departamento al que pertenece |
| `id` | `BIGSERIAL` | UNIQUE | Identificador numérico estable |

---

### 4. `personal_data`
Datos de perfil extendidos del usuario (onboarding).

| Columna | Tipo | Constraints | Descripción |
|---------|------|-------------|-------------|
| `id` | `BIGSERIAL` | PK | |
| `user_id` | `BIGINT` | NOT NULL, UNIQUE, FK → `users(id)` ON DELETE CASCADE | |
| `institutional_email` | `VARCHAR(255)` | NOT NULL, UNIQUE | Email `@fi.uba.ar` |
| `padron` | `VARCHAR(30)` | | Número de padrón |
| `first_name` | `VARCHAR(30)` | | |
| `last_name` | `VARCHAR(30)` | | |
| `career_code` | `VARCHAR(3)` | FK → `careers(code)` | |
| `phone` | `VARCHAR(30)` | | |
| `bio` | `VARCHAR(300)` | | |
| `avatar_url` | `VARCHAR(500)` | | URL de avatar |

---

### 5. `social_networks`
Redes sociales del perfil.

| Columna | Tipo | Constraints | Descripción |
|---------|------|-------------|-------------|
| `id` | `BIGSERIAL` | PK | |
| `personal_data_id` | `BIGINT` | NOT NULL, FK → `personal_data(id)` ON DELETE CASCADE | |
| `name` | `VARCHAR(50)` | NOT NULL | Nombre de la red (ej: `linkedin`, `github`) |
| `url` | `VARCHAR(500)` | NOT NULL | URL completa |

---

### 6. `preferences`
Preferencias de campus y turno (onboarding).

| Columna | Tipo | Constraints | Descripción |
|---------|------|-------------|-------------|
| `id` | `BIGSERIAL` | PK | |
| `user_id` | `BIGINT` | NOT NULL, UNIQUE, FK → `users(id)` ON DELETE CASCADE | |
| `campus` | `VARCHAR(20)` | NOT NULL, CHECK ∈ (`PASEO_COLON`, `LAS_HERAS`) | |
| `shift` | `VARCHAR(10)` | NOT NULL, CHECK ∈ (`MANANA`, `TARDE`, `NOCHE`) | |
| `created_at` | `TIMESTAMPTZ` | NOT NULL DEFAULT now() | |

---

### 7. `interests`
Intereses del usuario (múltiples por usuario).

| Columna | Tipo | Constraints | Descripción |
|---------|------|-------------|-------------|
| `id` | `BIGSERIAL` | PK | |
| `user_id` | `BIGINT` | NOT NULL, FK → `users(id)` ON DELETE CASCADE | |
| `interest` | `VARCHAR(30)` | NOT NULL, CHECK ∈ (`DEPORTES`, `PROYECTOS`, `TUTORIAS`, `DESARROLLO`, `INVESTIGACION`, `CULTURA`, `EMPRENDIMIENTOS`, `IDIOMAS`) | |
| `created_at` | `TIMESTAMPTZ` | NOT NULL DEFAULT now() | |
| | | UNIQUE (`user_id`, `interest`) | Un interés por usuario |

---

## Calendario Académico

### 8. `academic_events`
Eventos oficiales del calendario FIUBA.

| Columna | Tipo | Constraints | Descripción |
|---------|------|-------------|-------------|
| `id` | `BIGSERIAL` | PK | |
| `title` | `VARCHAR(200)` | NOT NULL | |
| `description` | `TEXT` | NOT NULL DEFAULT '' | |
| `start_date` | `DATE` | NOT NULL | |
| `end_date` | `DATE` | NOT NULL | CHECK `end_date >= start_date` |
| `category` | `VARCHAR(50)` | NOT NULL | `CLASES`, `EXAMENES`, `INTEGRADORAS`, `INSCRIPCIONES`, `TRAMITES`, `CURSOS_VERANO`, `CHARLAS`, `ACTIVIDADES` |
| `start_time` | `TIME` | | NULL = evento de todo el día |
| `end_time` | `TIME` | | |
| `created_at` | `TIMESTAMPTZ` | NOT NULL DEFAULT now() | |

**Índices**: `(start_date, end_date)`, `(category)`

---

### 9. `user_events`
Agenda personal del usuario (eventos guardados + eventos propios).

| Columna | Tipo | Constraints | Descripción |
|---------|------|-------------|-------------|
| `id` | `BIGSERIAL` | PK | |
| `user_id` | `BIGINT` | NOT NULL, FK → `users(id)` ON DELETE CASCADE | |
| `academic_event_id` | `BIGINT` | FK → `academic_events(id)` ON DELETE CASCADE | NULL = evento personal |
| `title` | `VARCHAR(200)` | NOT NULL | |
| `description` | `TEXT` | NOT NULL | |
| `start_date` | `DATE` | NOT NULL | |
| `end_date` | `DATE` | NOT NULL | CHECK `end_date >= start_date` |
| `category` | `VARCHAR(50)` | NOT NULL | |
| `color` | `VARCHAR(20)` | NOT NULL | Color hex para UI |
| `start_time` | `TIME` | | |
| `end_time` | `TIME` | | |
| `created_at` | `TIMESTAMPTZ` | NOT NULL DEFAULT now() | |

**Constraints**: UNIQUE (`user_id`, `academic_event_id`)
**Índices**: `(user_id)`, `(user_id, start_date, end_date)`

---

## Planes de Estudio y Materias (Catálogo Académico)

### 10. `academic_plans`
Planes de estudio por carrera.

| Columna | Tipo | Constraints | Descripción |
|---------|------|-------------|-------------|
| `career_code` | `VARCHAR(3)` | PK, FK → `careers(code)` | |
| `code` | `VARCHAR(20)` | PK | Código del plan (ej: `1986`, `2023`) |
| `name` | `VARCHAR(100)` | NOT NULL | Nombre legible |
| `enabled` | `BOOLEAN` | NOT NULL DEFAULT TRUE | Plan habilitado |

---

### 11. `academic_subjects`
Materias del catálogo. Identidad natural + surrogate `id`.

| Columna | Tipo | Constraints | Descripción |
|---------|------|-------------|-------------|
| `id` | `BIGSERIAL` | UNIQUE | Fila surrogate a la que apuntan `course_sections` y `exchange_requests` |
| `career_code` | `VARCHAR(3)` | PK, FK → `careers(code)` | |
| `plan_code` | `VARCHAR(20)` | PK, FK → `academic_plans(career_code, code)` | |
| `code` | `VARCHAR(20)` | PK | Código de materia (ej: `P23-AED`, `75.40`) |
| `name` | `VARCHAR(160)` | NOT NULL | Nombre oficial |
| `credits` | `INTEGER` | NOT NULL DEFAULT 0, CHECK >=0 | Créditos de la materia |
| `total_hours` | `INTEGER` | NOT NULL DEFAULT 0, CHECK >=0 | Carga horaria total |
| `min_approved_credits` | `INTEGER` | NOT NULL DEFAULT 0, CHECK >=0 | Créditos mínimos para cursar |
| `is_cbc` | `BOOLEAN` | NOT NULL DEFAULT FALSE | Pertenece al CBC |
| `requires_cbc` | `BOOLEAN` | NOT NULL DEFAULT FALSE | Requiere CBC completo |
| `category` | `VARCHAR(100)` | NOT NULL DEFAULT `Sin clasificar` | `CBC`, `Materias Obligatorias`, `Materias Electivas`, `Fin de Carrera`, etc. |

**PK compuesta**: `(career_code, plan_code, code)`
**FK**: `(career_code, plan_code)` → `academic_plans`

---

### 12. `academic_prerequisites`
Correlatividades entre materias (mismo plan).

| Columna | Tipo | Constraints | Descripción |
|---------|------|-------------|-------------|
| `career_code` | `VARCHAR(3)` | PK, FK | |
| `plan_code` | `VARCHAR(20)` | PK, FK | |
| `subject_code` | `VARCHAR(20)` | PK | Materia que tiene requisito |
| `required_code` | `VARCHAR(20)` | PK | Materia requerida (correlativa) |

**PK compuesta**: `(career_code, plan_code, subject_code, required_code)`
**FKs**: ambas a `academic_subjects(career_code, plan_code, code)`
**CHECK**: `subject_code <> required_code`

---

### 13. `academic_catalog_reviews`
Estado de verificación del catálogo por plan.

| Columna | Tipo | Constraints | Descripción |
|---------|------|-------------|-------------|
| `career_code` | `VARCHAR(3)` | PK, FK | |
| `plan_code` | `VARCHAR(20)` | PK, FK | |
| `verified` | `BOOLEAN` | NOT NULL DEFAULT FALSE | Catálogo verificado oficialmente |

**FK**: `(career_code, plan_code)` → `academic_plans`

---

## Progreso Académico del Usuario

### 14. `academic_profiles`
Perfil académico activo del usuario.

| Columna | Tipo | Constraints | Descripción |
|---------|------|-------------|-------------|
| `user_id` | `BIGINT` | PK, FK → `users(id)` ON DELETE CASCADE | |
| `career_code` | `VARCHAR(3)` | NOT NULL | |
| `plan_code` | `VARCHAR(20)` | NOT NULL | |
| `history_loaded` | `BOOLEAN` | NOT NULL DEFAULT FALSE | Historial migrado |
| | | FK (`career_code`, `plan_code`) → `academic_plans` | |

---

### 15. `academic_approved_subjects`
Materias aprobadas por el usuario.

| Columna | Tipo | Constraints | Descripción |
|---------|------|-------------|-------------|
| `user_id` | `BIGINT` | PK, FK → `users(id)` ON DELETE CASCADE | |
| `career_code` | `VARCHAR(3)` | PK | |
| `plan_code` | `VARCHAR(20)` | PK | |
| `subject_code` | `VARCHAR(20)` | PK | |
| `grade` | `SMALLINT` | CHECK BETWEEN 4 AND 10 | Nota |
| `approved_on` | `DATE` | | Fecha de aprobación |

**PK compuesta**: `(user_id, career_code, plan_code, subject_code)`
**FK**: `(career_code, plan_code, subject_code)` → `academic_subjects`

---

### 16. `academic_subject_courses`
Estado de cursada actual (en curso / aprobada).

| Columna | Tipo | Constraints | Descripción |
|---------|------|-------------|-------------|
| `user_id` | `BIGINT` | PK, FK → `users(id)` ON DELETE CASCADE | |
| `career_code` | `VARCHAR(3)` | PK | |
| `plan_code` | `VARCHAR(20)` | PK | |
| `subject_code` | `VARCHAR(20)` | PK | |
| `state` | `VARCHAR(16)` | NOT NULL, CHECK ∈ (`IN_PROGRESS`, `COMPLETED`) | |
| `grade` | `SMALLINT` | CHECK BETWEEN 1 AND 10 | Solo si `COMPLETED` |
| `completed_on` | `DATE` | | Solo si `COMPLETED` |

**CHECK**: `state = 'COMPLETED' OR (grade IS NULL AND completed_on IS NULL)`
**FK**: `(career_code, plan_code, subject_code)` → `academic_subjects`

---

### 17. `academic_subject_retakes`
Recursadas registradas (se conservan al aprobar).

| Columna | Tipo | Constraints | Descripción |
|---------|------|-------------|-------------|
| `user_id` | `BIGINT` | PK, FK → `users(id)` ON DELETE CASCADE | |
| `career_code` | `VARCHAR(3)` | PK | |
| `plan_code` | `VARCHAR(20)` | PK | |
| `subject_code` | `VARCHAR(20)` | PK | |

**FK**: `(career_code, plan_code, subject_code)` → `academic_subjects`

---

## Oferta Académica (Cursadas / Planificador)

### 18. `academic_periods`
Períodos académicos (año + cuatrimestre).

| Columna | Tipo | Constraints | Descripción |
|---------|------|-------------|-------------|
| `id` | `BIGSERIAL` | PK | |
| `year` | `INTEGER` | NOT NULL | |
| `semester` | `INTEGER` | NOT NULL | |
| `start_date` | `DATE` | NOT NULL | |
| `end_date` | `DATE` | NOT NULL | |
| | | UNIQUE (`year`, `semester`) | |

---

### 19. `course_sections`
Comisiones/cursos de una materia en un período (las materias apuntan directamente a `academic_subjects`).

| Columna | Tipo | Constraints | Descripción |
|---------|------|-------------|-------------|
| `id` | `BIGSERIAL` | PK | |
| `subject_id` | `BIGINT` | NOT NULL, FK → `academic_subjects(id)` | |
| `academic_period_id` | `BIGINT` | NOT NULL, FK → `academic_periods(id)` | |
| `course_code` | `VARCHAR(30)` | NOT NULL | Código de comisión (ej: `K3001`) |
| `capacity` | `INTEGER` | | Cupo (NULL = sin límite conocido) |
| `campus` | `VARCHAR(20)` | NOT NULL | `PASEO_COLON`, `LAS_HERAS` (sin CHECK en DB) |
| `modality` | `VARCHAR(30)` | NOT NULL | `PRESENCIAL`, `VIRTUAL`, `HIBRIDA` (sin CHECK en DB) |
| | | UNIQUE (`subject_id`, `academic_period_id`, `course_code`) | |

---

### 20. `section_professors`
Profesores por comisión (varios por comisión).

| Columna | Tipo | Constraints | Descripción |
|---------|------|-------------|-------------|
| `section_id` | `BIGINT` | PK, FK → `course_sections(id)` ON DELETE CASCADE | |
| `professor` | `VARCHAR(150)` | PK | Nombre del docente |

---

### 21. `section_schedules`
Horarios de cada comisión.

| Columna | Tipo | Constraints | Descripción |
|---------|------|-------------|-------------|
| `id` | `BIGSERIAL` | PK | |
| `section_id` | `BIGINT` | NOT NULL, FK → `course_sections(id)` ON DELETE CASCADE | |
| `day_of_week` | `VARCHAR(16)` | NOT NULL | `MONDAY`, `TUESDAY`, etc. |
| `start_time` | `TIME` | NOT NULL | |
| `end_time` | `TIME` | NOT NULL | |
| `class_type` | `VARCHAR(30)` | NOT NULL | `TEORICA`, `PRACTICA`, `LABORATORIO`, etc. |

---

## Intercambio de Comisiones (Exchange)

### 22. `exchange_requests`
Solicitud de intercambio de comisión.

| Columna | Tipo | Constraints | Descripción |
|---------|------|-------------|-------------|
| `id` | `BIGSERIAL` | PK | |
| `user_id` | `BIGINT` | NOT NULL, FK → `users(id)` ON DELETE CASCADE | |
| `subject_id` | `BIGINT` | NOT NULL, FK → `academic_subjects(id)` ON DELETE CASCADE | |
| `academic_period_id` | `BIGINT` | NOT NULL, FK → `academic_periods(id)` ON DELETE CASCADE | |
| `from_section_id` | `BIGINT` | NOT NULL, FK → `course_sections(id)` ON DELETE CASCADE | Comisión actual |
| `to_section_id` | `BIGINT` | NOT NULL, FK → `course_sections(id)` ON DELETE CASCADE | Comisión deseada |
| `status` | `VARCHAR(20)` | NOT NULL | `PENDING`, `MATCHED`, `ACCEPTED`, `REJECTED`, `CANCELLED` |
| `accepted_at` | `TIMESTAMPTZ` | | Cuando se acepta el match |
| `created_at` | `TIMESTAMPTZ` | NOT NULL DEFAULT now() | |

**Constraints**: `CHECK (from_section_id <> to_section_id)`, UNIQUE parcial por (`user_id`, `subject_id`, `academic_period_id`) WHERE status IN (`PENDING`,`MATCHED`,`ACCEPTED`)

---

### 23. `exchange_matches`
Matches entre solicitudes compatibles.

| Columna | Tipo | Constraints | Descripción |
|---------|------|-------------|-------------|
| `id` | `BIGSERIAL` | PK | |
| `request_a_id` | `BIGINT` | NOT NULL, UNIQUE, FK → `exchange_requests(id)` ON DELETE CASCADE | |
| `request_b_id` | `BIGINT` | NOT NULL, UNIQUE, FK → `exchange_requests(id)` ON DELETE CASCADE | |
| `created_at` | `TIMESTAMPTZ` | NOT NULL DEFAULT now() | |

**Constraints**: `CHECK (request_a_id < request_b_id)`

---

## Foros Académicos

### 24. `forum_subjects`
Materia canónica del foro.

| Columna | Tipo | Constraints | Descripción |
|---------|------|-------------|-------------|
| `code` | `VARCHAR(20)` | PK | Código canónico del foro |
| `name` | `VARCHAR(160)` | NOT NULL | Nombre de la materia |

---

### 25. `forum_subject_codes`
Equivalencias de códigos del catálogo a materia canónica del foro.

| Columna | Tipo | Constraints | Descripción |
|---------|------|-------------|-------------|
| `code` | `VARCHAR(20)` | PK | Código del catálogo |
| `forum_subject_code` | `VARCHAR(20)` | NOT NULL, FK → `forum_subjects(code)` | Materia canónica |

**Índices**: `idx_forum_subject_codes_forum_subject_code`

---

### 26. `professorships`
Cátedra dentro de una materia canónica.

| Columna | Tipo | Constraints | Descripción |
|---------|------|-------------|-------------|
| `id` | `BIGSERIAL` | PK | |
| `subject_code` | `VARCHAR(20)` | NOT NULL, FK → `forum_subjects(code)` | |
| `name` | `VARCHAR(120)` | NOT NULL | Nombre de la cátedra |
| | | UNIQUE (`subject_code`,`name`) | |
| | | UNIQUE (`id`,`subject_code`) | Habilita FK compuesta |

**Índices**: `idx_professorships_subject_code`

---

### 27. `professorship_professors`
Profesores asociados a una cátedra.

| Columna | Tipo | Constraints | Descripción |
|---------|------|-------------|-------------|
| `professorship_id` | `BIGINT` | PK, FK → `professorships(id)` ON DELETE CASCADE | |
| `professor_name` | `VARCHAR(150)` | PK | Nombre del docente |

---

### 28. `topics`
Temas cerrados por materia canónica.

| Columna | Tipo | Constraints | Descripción |
|---------|------|-------------|-------------|
| `id` | `BIGSERIAL` | PK | |
| `subject_code` | `VARCHAR(20)` | NOT NULL, FK → `forum_subjects(code)` | |
| `name` | `VARCHAR(120)` | NOT NULL | |
| `position` | `INT` | NOT NULL DEFAULT 0 | Orden |
| | | UNIQUE (`subject_code`,`name`) | |
| | | UNIQUE (`id`,`subject_code`) | Habilita FK compuesta |

**Índices**: `idx_topics_subject_code`

---

### 29. `posts`
Publicaciones de consulta o material.

| Columna | Tipo | Constraints | Descripción |
|---------|------|-------------|-------------|
| `id` | `BIGSERIAL` | PK | |
| `author_id` | `BIGINT` | NOT NULL, FK → `users(id)` ON DELETE CASCADE | |
| `type` | `VARCHAR(10)` | NOT NULL, CHECK ∈ (`QUESTION`,`MATERIAL`) | |
| `subject_code` | `VARCHAR(20)` | NOT NULL | |
| `professorship_id` | `BIGINT` | NULL | Cátedra, opcional para material general |
| `topic_id` | `BIGINT` | NOT NULL | |
| `title` | `VARCHAR(200)` | NOT NULL, CHECK btrim<>'' | |
| `body` | `TEXT` | NOT NULL, CHECK btrim<>'' y <=4000 | |
| `material_kind` | `VARCHAR(20)` | NULL, CHECK ∈ (`APUNTE`,`EJERCICIO_RESUELTO`,`RESUMEN`,`OTRO`) | |
| `created_at` | `TIMESTAMPTZ` | NOT NULL DEFAULT now() | |
| `outdated` | `BOOLEAN` | NOT NULL DEFAULT FALSE | Marca manual del autor; agregada por `V11__post_outdated.sql` |
| | | FK (`professorship_id`,`subject_code`) → `professorships(id,subject_code)` | |
| | | FK (`topic_id`,`subject_code`) → `topics(id,subject_code)` | |

**Índices**: `idx_posts_author_id`, `idx_posts_subject_prof_topic_created`, `idx_posts_subject_topic_type_created`

---

### 30. `post_links`
Links adjuntos a material.

| Columna | Tipo | Constraints | Descripción |
|---------|------|-------------|-------------|
| `id` | `BIGSERIAL` | PK | |
| `post_id` | `BIGINT` | NOT NULL, FK → `posts(id)` ON DELETE CASCADE | |
| `url` | `VARCHAR(2048)` | NOT NULL, CHECK url ~* '^https?://' | |
| `created_at` | `TIMESTAMPTZ` | NOT NULL DEFAULT now() | |

**Índices**: `idx_post_links_post_id`

---

### 31. `comments`
Comentarios a publicaciones.

| Columna | Tipo | Constraints | Descripción |
|---------|------|-------------|-------------|
| `id` | `BIGSERIAL` | PK | |
| `post_id` | `BIGINT` | NOT NULL, FK → `posts(id)` ON DELETE CASCADE | |
| `author_id` | `BIGINT` | NOT NULL, FK → `users(id)` ON DELETE CASCADE | |
| `body` | `TEXT` | NOT NULL, CHECK btrim<>'' y <=2000 | |
| `created_at` | `TIMESTAMPTZ` | NOT NULL DEFAULT now() | |

**Índices**: `idx_comments_post_id_created`, `idx_comments_author_id`

---

### 32. `material_ratings`
Valoraciones “útil” de material.

| Columna | Tipo | Constraints | Descripción |
|---------|------|-------------|-------------|
| `post_id` | `BIGINT` | PK, FK → `posts(id)` ON DELETE CASCADE | |
| `user_id` | `BIGINT` | PK, FK → `users(id)` ON DELETE CASCADE | |
| `created_at` | `TIMESTAMPTZ` | NOT NULL DEFAULT now() | |

**Índices**: `idx_material_ratings_user_id`

---

### 33. `notifications`
Notificaciones de comentarios en posts.

| Columna | Tipo | Constraints | Descripción |
|---------|------|-------------|-------------|
| `id` | `BIGSERIAL` | PK | |
| `user_id` | `BIGINT` | NOT NULL, FK → `users(id)` ON DELETE CASCADE | Destinatario |
| `type` | `VARCHAR(30)` | NOT NULL, CHECK = `POST_COMMENTED` | |
| `actor_id` | `BIGINT` | NOT NULL, FK → `users(id)` ON DELETE CASCADE | Quien comentó |
| `post_id` | `BIGINT` | NOT NULL, FK → `posts(id)` ON DELETE CASCADE | |
| `comment_id` | `BIGINT` | NOT NULL, FK → `comments(id)` ON DELETE CASCADE | |
| `read_at` | `TIMESTAMPTZ` | NULL | |
| `created_at` | `TIMESTAMPTZ` | NOT NULL DEFAULT now() | |

**Índices**: `idx_notifications_user_created`, `idx_notifications_user_unread` (parcial), `idx_notifications_actor_id`, `idx_notifications_post_id`, `idx_notifications_comment_id`

---

## Resumen de Relaciones

```
users (1) ─────< (1) personal_data
users (1) ─────< (1) preferences
users (1) ─────< (N) interests
users (1) ─────< (N) social_networks (vía personal_data)

users (1) ─────< (N) user_events
academic_events (1) ─────< (N) user_events

careers (1) ─────< (N) academic_plans
academic_plans (1) ─────< (N) academic_subjects
academic_subjects (1) ─────< (N) academic_prerequisites (self-ref)
academic_plans (1) ─────< (1) academic_catalog_reviews

users (1) ─────< (1) academic_profiles
users (1) ─────< (N) academic_approved_subjects
users (1) ─────< (N) academic_subject_courses
users (1) ─────< (N) academic_subject_retakes

academic_periods (1) ─────< (N) course_sections
academic_subjects (1) ─────< (N) course_sections
course_sections (1) ─────< (N) section_professors
course_sections (1) ─────< (N) section_schedules

users (1) ─────< (N) exchange_requests
academic_subjects (1) ─────< (N) exchange_requests
academic_periods (1) ─────< (N) exchange_requests
course_sections (1) ─────< (N) exchange_requests (from_section)
course_sections (1) ─────< (N) exchange_requests (to_section)
exchange_requests (1) ─────< (1) exchange_matches (request_a)
exchange_requests (1) ─────< (1) exchange_matches (request_b)

forum_subjects (1) ─────< (N) forum_subject_codes
forum_subjects (1) ─────< (N) professorships
professorships (1) ─────< (N) professorship_professors
forum_subjects (1) ─────< (N) topics
forum_subjects (1) ─────< (N) posts
users (1) ─────< (N) posts
professorships (1) ─────< (N) posts
topics (1) ─────< (N) posts
posts (1) ─────< (N) post_links
posts (1) ─────< (N) comments
users (1) ─────< (N) comments
posts (1) ─────< (N) material_ratings
users (1) ─────< (N) material_ratings
users (1) ─────< (N) notifications
users (1) ─────< (N) notifications (actor)
posts (1) ─────< (N) notifications
comments (1) ─────< (N) notifications
```

---

## Datos Semilla (Seeds)

- **departments**: 12 registros (códigos 61, 81, 62, 82, 63, 83, 66, 86, 71, 91, 75, 95)
- **careers**: 13 carreras FIUBA
- **academic_plans**: Plan `unassigned` genérico + planes 1986 y 2023 para Informática (036)
- **academic_subjects**: Carga vía `AcademicCatalogSeed` desde `academic_catalog_2023.json`
- **academic_prerequisites**: Correlatividades completas para ambos planes
- **academic_events**: Eventos 2026 desde `academic_events_2026.json`
- **academic_periods**: Período 2026/2 (2026-08-01 a 2026-12-31)

---

## Índices Principales

| Tabla | Índice |
|-------|--------|
| `academic_events` | `(start_date, end_date)`, `(category)` |
| `user_events` | `(user_id)`, `(user_id, start_date, end_date)` |
| `course_sections` | `(subject_id, academic_period_id, course_code)` UNIQUE |
| `academic_prerequisites` | PK compuesta cubre lookups de correlativas |
| `academic_approved_subjects` | PK compuesta cubre consultas de historial |
| `exchange_requests` | Índice único parcial por (`user_id`, `subject_id`, `academic_period_id`) WHERE status IN (`PENDING`,`MATCHED`,`ACCEPTED`) |
| `exchange_requests` | `idx_exchange_user` y `idx_exchange_inverse_lookup` |
| `forum_subject_codes` | `idx_forum_subject_codes_forum_subject_code` |
| `professorships` | `idx_professorships_subject_code` |
| `topics` | `idx_topics_subject_code` |
| `posts` | `idx_posts_author_id`, `idx_posts_subject_prof_topic_created`, `idx_posts_subject_topic_type_created` |
| `post_links` | `idx_post_links_post_id` |
| `comments` | `idx_comments_post_id_created`, `idx_comments_author_id` |
| `material_ratings` | `idx_material_ratings_user_id` |
| `notifications` | `idx_notifications_user_created`, `idx_notifications_user_unread` parcial, `idx_notifications_actor_id`, `idx_notifications_post_id`, `idx_notifications_comment_id` |

---

## Notas de Evolución

1. **V20261016120000**: `users` inicial con campos básicos
2. **V20261016130000**: Separación `personal_data`, `careers`, `departments`, `social_networks`
3. **V20261017120000**: Flag `onboarding_completed` en `users`
4. **V20261017130000**: `preferences` + `interests`
5. **V20261018120000**: `avatar_url` en `personal_data`
6. **V20261022-23**: Calendario académico → `academic_events` + `user_events`
7. **V20261023**: Catálogo académico → `academic_plans`, `academic_subjects`, `academic_prerequisites`, `academic_approved_subjects`, `academic_catalog_reviews`, `academic_profiles`
8. **V20261024**: Oferta académica → `academic_periods`, `course_sections`, `section_professors`, `section_schedules` (unificado a `academic_subjects`)
9. **V20261024**: Exchange → `exchange_requests`, `exchange_matches` (apuntando a `academic_subjects`)
10. **V20261025**: Planes Informática 2023/1986, categorías, CBC, flags
11. **V20261026**: Progreso usuario → `academic_subject_courses`, `academic_subject_retakes`
12. **V20261027**: Normalización claves carreras, renombrado categoría "Fin de Carrera"
13. **V20261028**: Horarios en eventos, renombrado plan dev → 2023
14. **Sprint 4 (Squash)**: Modelo unificado de materias. Se eliminaron `subjects` y `study_plans`; `course_sections` y `exchange_requests` apuntan ahora a la fila surrogate `id` de `academic_subjects`. Migraciones históricas consolidadas en `V1__init_schema.sql`.
15. **V1__init_schema.sql**: Incluye el esquema de foros académicos
    (`forum_subjects`, `forum_subject_codes`, `professorships`,
    `professorship_professors`, `topics`, `posts`, `post_links`, `comments`,
    `material_ratings`, `notifications`).
16. **V13 - V16**: Eventos académicos y talleres (V13), grupos de trabajo (V14), sistema de notificaciones (V15) y reportes de foros (V16).
17. **V17__add_connections_requests_blocks.sql**: Conexiones académicas entre usuarios (`user_connections`), solicitudes (`connection_requests`), bloqueos (`user_blocks`) y cooldowns tras rechazo (`connection_rejection_cooldowns`).
18. **V18__unified_content_ratings.sql**: Esquema unificado y polimórfico de valoraciones (`content_ratings`, `rateable_content_types`). Migración de votos de `material_ratings` y `comment_ratings`.
19. **V19__private_messaging_system.sql**: Sistema de mensajería privada 1 a 1 entre usuarios conectados (`conversations` y `messages`). Conservación de historial en modo solo lectura ante desconexión o revocación de conexión.