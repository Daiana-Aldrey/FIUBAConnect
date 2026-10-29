# Esquema de Base de Datos - fiubaConnect

> Fuente de verdad: migraciones Flyway en `backend/src/main/resources/db/migration/`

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
| `career` | `VARCHAR(100)` | | Carrera (legacy, ver `personal_data.career_code`) |
| `onboarding_completed` | `BOOLEAN` | NOT NULL DEFAULT FALSE | Flag de onboarding |
| `created_at` | `TIMESTAMPTZ` | NOT NULL DEFAULT now() | |
| `updated_at` | `TIMESTAMPTZ` | NOT NULL DEFAULT now() | |

> **Nota**: campos `email`, `first_name`, `last_name`, `phone`, `bio` migrados a `personal_data` en V20261016130000.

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
| `id` | `BIGSERIAL` | UNIQUE | Surrogate key añadida en V20261024140000 |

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
| `avatar_url` | `VARCHAR(500)` | | URL de avatar (añadida en V20261018120000) |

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
| `start_time` | `TIME` | | NULL = todo el día (V20261028120000) |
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
| `description` | `TEXT` | NOT NULL DEFAULT '' | |
| `start_date` | `DATE` | NOT NULL | |
| `end_date` | `DATE` | NOT NULL | CHECK `end_date >= start_date` |
| `category` | `VARCHAR(50)` | NOT NULL | |
| `color` | `VARCHAR(20)` | NOT NULL | Color hex para UI |
| `start_time` | `TIME` | | (V20261028120000) |
| `end_time` | `TIME` | | |
| `created_at` | `TIMESTAMPTZ` | NOT NULL DEFAULT now() | |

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
| `enabled` | `BOOLEAN` | NOT NULL DEFAULT TRUE | Plan habilitado (V20261025140000) |

---

### 11. `academic_subjects`
Materias del catálogo (compuesto por carrera + plan + código).

| Columna | Tipo | Constraints | Descripción |
|---------|------|-------------|-------------|
| `career_code` | `VARCHAR(3)` | PK, FK → `academic_plans(career_code)` | |
| `plan_code` | `VARCHAR(20)` | PK, FK → `academic_plans(career_code, code)` | |
| `code` | `VARCHAR(20)` | PK | Código de materia (ej: `P23-AED`, `75.40`) |
| `name` | `VARCHAR(150)` | NOT NULL | Nombre oficial |
| `credits` | `INTEGER` | NOT NULL | Créditos de la materia |
| `min_approved_credits` | `INTEGER` | NOT NULL DEFAULT 0 | Créditos mínimos para cursar |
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
| `grade` | `SMALLINT` | CHECK BETWEEN 1 AND 10 | Nota |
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

### 18. `study_plans`
Planes de estudio para la oferta (mapeo a `academic_plans` con surrogate key).

| Columna | Tipo | Constraints | Descripción |
|---------|------|-------------|-------------|
| `id` | `BIGSERIAL` | PK | |
| `career_id` | `BIGINT` | NOT NULL, FK → `careers(id)` | |
| `code` | `VARCHAR(20)` | NOT NULL | Código del plan |
| `name` | `VARCHAR(150)` | NOT NULL | |
| `is_active` | `BOOLEAN` | NOT NULL | |
| | | UNIQUE (`career_id`, `code`) | |

---

### 19. `academic_periods`
Períodos académicos (año + cuatrimestre).

| Columna | Tipo | Constraints | Descripción |
|---------|------|-------------|-------------|
| `id` | `BIGSERIAL` | PK | |
| `year` | `INTEGER` | NOT NULL | |
| `semester` | `INTEGER` | NOT NULL | 1 o 2 |
| `start_date` | `DATE` | NOT NULL | |
| `end_date` | `DATE` | NOT NULL | |
| | | UNIQUE (`year`, `semester`) | |

---

### 20. `subjects`
Materias ofertadas en un plan (oferta académica).

| Columna | Tipo | Constraints | Descripción |
|---------|------|-------------|-------------|
| `id` | `BIGSERIAL` | PK | |
| `study_plan_id` | `BIGINT` | NOT NULL, FK → `study_plans(id)` | |
| `code` | `VARCHAR(20)` | NOT NULL | Código materia |
| `name` | `VARCHAR(150)` | NOT NULL | |
| `department_code` | `VARCHAR(2)` | NOT NULL, FK → `departments(code)` | |
| | | UNIQUE (`study_plan_id`, `code`) | |

---

### 21. `course_sections` (antes `sections`)
Comisiones/cursos de una materia en un período.

| Columna | Tipo | Constraints | Descripción |
|---------|------|-------------|-------------|
| `id` | `BIGSERIAL` | PK | |
| `subject_id` | `BIGINT` | NOT NULL, FK → `subjects(id)` | |
| `academic_period_id` | `BIGINT` | NOT NULL, FK → `academic_periods(id)` | |
| `course_code` | `VARCHAR(30)` | NOT NULL | Código de comisión (ej: `K3001`) |
| `capacity` | `INTEGER` | NOT NULL | Cupo (NULL = sin límite conocido, V20261024160000) |
| `campus` | `VARCHAR(20)` | NOT NULL | `PASEO_COLON`, `LAS_HERAS` |
| `modality` | `VARCHAR(30)` | NOT NULL | `PRESENCIAL`, `VIRTUAL`, `HIBRIDA` |
| | | UNIQUE (`subject_id`, `academic_period_id`, `course_code`) | |

---

### 22. `section_professors`
Profesores por comisión (varios por comisión).

| Columna | Tipo | Constraints | Descripción |
|---------|------|-------------|-------------|
| `section_id` | `BIGINT` | PK, FK → `course_sections(id)` ON DELETE CASCADE | |
| `professor` | `VARCHAR(150)` | PK | Nombre del docente |

---

### 23. `section_schedules`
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

### 24. `exchange_requests`
Solicitud de intercambio de comisión.

| Columna | Tipo | Constraints | Descripción |
|---------|------|-------------|-------------|
| `id` | `BIGSERIAL` | PK | |
| `user_id` | `BIGINT` | NOT NULL, FK → `users(id)` ON DELETE CASCADE | |
| `subject_id` | `BIGINT` | NOT NULL, FK → `subjects(id)` ON DELETE CASCADE | |
| `academic_period_id` | `BIGINT` | NOT NULL, FK → `academic_periods(id)` ON DELETE CASCADE | |
| `from_section_id` | `BIGINT` | NOT NULL, FK → `course_sections(id)` ON DELETE CASCADE | Comisión actual |
| `to_section_id` | `BIGINT` | NOT NULL, FK → `course_sections(id)` ON DELETE CASCADE | Comisión deseada |
| `status` | `VARCHAR(20)` | NOT NULL | `PENDING`, `MATCHED`, `COMPLETED`, `CANCELLED`, `EXPIRED` |
| `accepted_at` | `TIMESTAMPTZ` | | Cuando se acepta el match |
| `created_at` | `TIMESTAMPTZ` | NOT NULL DEFAULT now() | |

---

### 25. `exchange_matches`
Matches entre dos solicitudes compatibles (A quiere la comisión de B y viceversa).

| Columna | Tipo | Constraints | Descripción |
|---------|------|-------------|-------------|
| `id` | `BIGSERIAL` | PK | |
| `request_a_id` | `BIGINT` | NOT NULL, UNIQUE, FK → `exchange_requests(id)` ON DELETE CASCADE | |
| `request_b_id` | `BIGINT` | NOT NULL, UNIQUE, FK → `exchange_requests(id)` ON DELETE CASCADE | |
| `created_at` | `TIMESTAMPTZ` | NOT NULL DEFAULT now() | |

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

careers (1) ─────< (N) study_plans
study_plans (1) ─────< (N) subjects
academic_periods (1) ─────< (N) course_sections
subjects (1) ─────< (N) course_sections
course_sections (1) ─────< (N) section_professors
course_sections (1) ─────< (N) section_schedules

users (1) ─────< (N) exchange_requests
subjects (1) ─────< (N) exchange_requests
academic_periods (1) ─────< (N) exchange_requests
course_sections (1) ─────< (N) exchange_requests (from_section)
course_sections (1) ─────< (N) exchange_requests (to_section)
exchange_requests (1) ─────< (1) exchange_matches (request_a)
exchange_requests (1) ─────< (1) exchange_matches (request_b)
```

---

## Datos Semilla (Seeds)

- **departments**: 9 registros (códigos 61, 81, 62, 82, 63, 83, 66, 86, 71, 91, 75, 95)
- **careers**: 10 carreras FIUBA
- **academic_plans**: Plan `unassigned` genérico + planes 1986 y 2023 para Informática (036)
- **academic_subjects**: ~53 materias Plan 2023 Informática + ~108 materias Plan 1986 Informática
- **academic_prerequisites**: Correlatividades completas para ambos planes
- **academic_events**: Eventos 2026 desde `academic_events_2026.json`

---

## Índices Principales

| Tabla | Índice |
|-------|--------|
| `academic_events` | `(start_date, end_date)`, `(category)` |
| `user_events` | `(user_id)`, `(user_id, start_date, end_date)` |
| `course_sections` | `(subject_id, academic_period_id, course_code)` UNIQUE |
| `academic_prerequisites` | PK compuesta cubre lookups de correlativas |
| `academic_approved_subjects` | PK compuesta cubre consultas de historial |
| `exchange_requests` | FKs cubren joins habituales |

---

## Notas de Evolución

1. **V20261016120000**: `users` inicial con campos básicos
2. **V20261016130000**: Separación `personal_data`, `careers`, `departments`, `social_networks`
3. **V20261017120000**: Flag `onboarding_completed` en `users`
4. **V20261017130000**: `preferences` + `interests`
5. **V20261018120000**: `avatar_url` en `personal_data`
6. **V20261022-23**: Calendario académico → `academic_events` + `user_events`
7. **V20261023**: Catálogo académico → `academic_plans`, `academic_subjects`, `academic_prerequisites`, `academic_approved_subjects`, `academic_catalog_reviews`, `academic_profiles`
8. **V20261024**: Oferta académica → `study_plans`, `academic_periods`, `subjects`, `course_sections`, `section_professors`, `section_schedules`
9. **V20261024**: Exchange → `exchange_requests`, `exchange_matches`
10. **V20261025**: Planes Informática 2023/1986, categorías, CBC, flags
11. **V20261026**: Progreso usuario → `academic_subject_courses`, `academic_subject_retakes`
12. **V20261027**: Normalización claves carreras, renombrado categoría "Fin de Carrera"
13. **V20261028**: Horarios en eventos, renombrado plan dev → 2023