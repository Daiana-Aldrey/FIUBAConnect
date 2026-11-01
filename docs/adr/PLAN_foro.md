# PLAN_foro.md — Foros académicos (HU14, HU15, HU17)

**Estado:** Implementado
**Ubicación sugerida:** `docs/adr/PLAN_foro.md`
**Relacionado:** `docs/adr/foro_spec.md`

> **Cómo leer este documento.** Las secciones 1 y 2 son el análisis y las decisiones. Las secciones 3 a 6 son el diseño técnico (BDD, API, seguridad, frontend). La sección 7 son las tasks, la 8 la trazabilidad y la 9 los tests y la Definition of Done. Todo lo que figura como "[VERIFICAR]" es una afirmación que el agente debe confirmar en el código real antes de ejecutar la task; si no coincide, se corrige el plan y se avisa.

---

## 0. Resumen de cambios respecto a versiones anteriores

- Se unificaron las cuatro versiones previas y se recuperó el detalle perdido en la última (contrato de API completo, tasks con archivos/criterios/tests, trazabilidad, DoD, política de links).
- **Anclaje a una materia canónica del foro** (`forum_subjects`) con una tabla de equivalencias de códigos (`forum_subject_codes`). Ya no existen `subjects` ni `study_plans`; el catálogo es `academic_subjects` (una fila por carrera, plan y código), y una misma materia puede tener códigos distintos según el plan.
- **`topic_id` pasa a `NOT NULL`** (HU14-CA2 y HU17-CA2 exigen tema). `professorship_id` es obligatorio solo para consultas.
- **Integridad declarativa:** FKs compuestas `(id, subject_code)` en vez de triggers.
- **Material solo con links** (tabla `post_links`): no hay almacenamiento persistente para archivos. Se cumple "el material exige al menos un adjunto o link" con links.
- **Endpoints de consulta y de material separados** (`/posts/questions`, `/posts/materials`) para validar por tipo sin ambigüedad. Ambos se envían como JSON.
- **Valoración idempotente** (`PUT`/`DELETE /rating`) en lugar de `POST` con 409: más simple para el frontend y sin condiciones de carrera.
- Se eliminaron `updated_at` (no hay edición en las HU), `deleted_at` y estados de notificación (`deleted`/`resolved`), y el polling/websocket.
- Se agregó una **task de verificación previa (T0)**: convenciones del repo (migraciones, tests, errores, guarda de onboarding, inventario del frontend y especificación de UI).
- Orden de tasks corregido: cada pieza de frontend depende solo de APIs creadas en tasks anteriores.
- Se definieron qué queda **fuera de alcance** y se listaron preguntas abiertas en la sección 10.
- **Ajustes por la BDD limpia (`docs/bdd.md`, Sprint 4):**
  - Se eliminó la migración de datos de cátedras desde `section_professors`: tras el squash no hay datos de oferta.
  - **Alcance acotado a la funcionalidad:** la carga de datos iniciales (materias del foro, equivalencias de códigos, cátedras y temas) queda **para después**. Las tablas se crean vacías y los tests usan fixtures propios (T2).
  - Se confirmó `academic_subject_courses.state ∈ (IN_PROGRESS, COMPLETED)`.
  - Los tipos de columnas nuevas se alinean con la BDD (`VARCHAR(20)` para códigos de materia, `VARCHAR(150)` para nombres de profesor).
  - Se agregaron índices en todas las FKs (convención del repo).
  - La nueva migración sigue el esquema posterior al squash (`V1__init_schema.sql` → `V2__...`).
  - La task de documentación sigue el formato real de `docs/bdd.md` y pide regenerar el diagrama ER, que todavía muestra `subjects` y `study_plans`.
- **Ajustes v7 (respuestas del usuario):**
  - **Sin archivos adjuntos:** no hay almacenamiento persistente. Se eliminaron `post_attachments`, multipart, validación con Tika, almacenamiento en disco, límites de tamaño, `GET /attachments/{id}` y las respuestas 413/415. El material lleva solo links (`post_links`). Las consultas no llevan adjuntos ni imágenes.
  - **Publicación abierta:** cualquier estudiante con onboarding completo publica en cualquier foro (confirmado).
  - **Borrado de cuenta:** no influye en el foro. Se mantiene la convención del repo (`ON DELETE CASCADE` hacia `users`) y se quitó de riesgos y preguntas.
  - **Diseño:** no existe ninguno. Se crea uno **minimalista, derivado del frontend existente** (sección 6.0). El entregable de T0 incluye la especificación de UI para que la valides antes de construir pantallas.

---

## 1. Contexto y análisis

### 1.1 Infraestructura existente (reportada por el análisis previo)

- **Backend:** Spring Boot, Java 21, Gradle. Organización por feature con capas `api`, `domain`, `application`, `infrastructure`. `ddl-auto: validate`; Flyway es el único responsable del esquema (`backend/src/main/resources/db/migration/`). Testcontainers PostgreSQL ya en uso (`OnboardingPreferencesIntegrationTest`, `AcademicStatusIntegrationTest`).
- **Auth:** Google OAuth2, cookie HttpOnly, CSRF con header `X-XSRF-TOKEN`. Errores de validación con formato `{errors:[{field,message}]}`.
- **BDD:** `snake_case`, `BIGSERIAL`, `TIMESTAMPTZ DEFAULT now()`, `ON DELETE CASCADE` donde corresponde, índices explícitos en FKs. Migraciones consolidadas en `V1__init_schema.sql` (Sprint 4). Documentación en `docs/bdd.md`.
- **API:** base `/api`, documentación en `docs/API.md`, Swagger UI en `/api/swagger-ui.html`.
- **Frontend:** React + Vite. `AppSidebar` tiene el ítem Foros deshabilitado ("Próximamente"). No existe ruta `/foros`, ni componentes, ni llamadas a la API de foros.

### 1.2 Estado del modelo de datos (según `docs/bdd.md` actualizado)

- La BDD fue limpiada y consolidada en `V1__init_schema.sql`. **Ya no existen `subjects` ni `study_plans`:** `course_sections.subject_id` y `exchange_requests.subject_id` apuntan a `academic_subjects(id)` (columna surrogate `UNIQUE`).
- `academic_subjects` tiene PK `(career_code, plan_code, code)`. Una materia compartida por varias carreras o planes ocupa varias filas, y `code` solo no identifica una fila. Los ejemplos del doc (`P23-AED`, `75.40`) sugieren que el código **cambia entre planes**.
- El catálogo se carga en runtime con `AcademicCatalogSeed` desde JSON, no por SQL. No hay seed de `course_sections` ni de `section_professors` (solo el período 2026/2): **no hay datos de oferta ni cátedras que migrar**.
- `academic_subject_courses(user_id, career_code, plan_code, subject_code, state, ...)` indica qué materias cursa el usuario, no en qué cátedra.
- `section_professors(section_id, professor VARCHAR(150))` guarda profesores como texto, por comisión.
- Autor y avatar: `users` + `personal_data(first_name VARCHAR(30), last_name VARCHAR(30), avatar_url VARCHAR(500))`. Los tres campos son opcionales.
- Formato de `docs/bdd.md`: tablas numeradas (Columna/Tipo/Constraints/Descripción), "Resumen de Relaciones", "Datos Semilla", "Índices Principales" y "Notas de Evolución".
- No existe ninguna tabla de foros.

### 1.3 Supuestos

- **No existe ningún diseño del foro.** Se crea uno minimalista, derivado del frontend existente (ver 6.0). La captura compartida (título, buscador, secciones "Tus cursos" / "Otros foros" y tarjetas de una línea) se usa solo como referencia de estructura, no de estilo.
- Cualquier estudiante autenticado con onboarding completo puede leer todos los foros y publicar en cualquiera, no solo en los de sus cursos (confirmado).
- `academic_subject_courses.state` ∈ (`IN_PROGRESS`, `COMPLETED`), confirmado en `docs/bdd.md`.
- No hay almacenamiento persistente para archivos: el material se comparte solo con links.

---

## 2. Decisiones de producto

| # | Decisión | Justificación |
|---|---|---|
| D1 | **"Tus cursos" a nivel materia:** se muestran todas las cátedras de las materias que el usuario cursa (`academic_subject_courses.state = IN_PROGRESS`). | `academic_subject_courses` no registra la cátedra del usuario. Evita una tabla nueva y un paso extra de onboarding. |
| D2 | **El material exige al menos un link válido** (hasta 5). No hay archivos en el MVP. Las consultas (HU14) no llevan adjuntos ni imágenes. | Un material sin contenido es indistinguible de una consulta. No hay almacenamiento persistente para archivos. |
| D3 | **Foro anclado a una materia canónica del foro** (`forum_subjects`), no a una fila del catálogo. Los códigos del catálogo se mapean con `forum_subject_codes`. | `academic_subjects` tiene una fila por (carrera, plan, código) y una misma materia puede tener códigos distintos según el plan. El alias evita foros duplicados sin tocar el catálogo. |
| D4 | **Un foro = una cátedra** (`professorship`). El material sin cátedra es "material general de la materia" y aparece dentro del foro de **todas** las cátedras de esa materia. | Da lugar al material sin cátedra (HU17-CA2) sin crear un foro extra. Se accede también por una vista de materia. |
| D5 | **Sin moderación, sin edición y sin borrado de publicaciones** en el MVP. Solo el autor borra su propio comentario. | Las HU no lo piden. Queda como evolución futura. |
| D6 | **Los temas son una lista cerrada por materia**, cargada por un proceso de datos posterior (fuera de este plan). Los usuarios no crean temas en el MVP. | Evita duplicados ("Recursión" / "recursion") y permite filtrar. |
| D7 | **Buscador de foros del lado cliente** sobre la lista ya cargada (materia, cátedra, profesor). Búsqueda de texto en publicaciones: fuera de alcance. | La lista de cátedras es chica; evita endpoint y extensión `unaccent`. |
| D8 | **Valoración = voto "útil"** de una persona por material, retirable, no sobre material propio. | Cumple HU17-CA6 con el modelo más simple. |
| D9 | **Contenido relacionado:** hasta **3** materiales de la misma materia y tema, priorizando la misma cátedra, luego el material general, luego otras cátedras; desempata por valoraciones y fecha. | HU17-CA7 no define límite ni orden. |
| D10 | **La carga de datos iniciales queda fuera de este plan** (materias del foro, equivalencias de códigos, cátedras, profesores y temas). Se hará después, por seed u otro medio. | Se prioriza la funcionalidad. El modelo ya contempla esos datos, así que cargarlos después no requiere cambios de esquema. |
| D11 | **Nombre del autor:** `first_name` + `last_name` de `personal_data`; si faltan, "Estudiante". No se expone el email. | Ambas columnas son opcionales en la BDD. |
| D12 | **Diseño minimalista nuevo, alineado al frontend existente** (ver 6.0): mismos tokens y componentes, sin dependencias de UI nuevas, sin decoración. | No hay diseño previo del foro y el resto de la app ya define el lenguaje visual. |
| D13 | **Publicación abierta:** cualquier estudiante con onboarding completo publica y comenta en cualquier foro. | Confirmado. Favorece que el conocimiento circule entre cátedras. |

---

## 3. Diseño de base de datos

Convenciones: las del repo (`snake_case`, `BIGSERIAL`, `TIMESTAMPTZ DEFAULT now()`, índices explícitos en FKs). Se usan `VARCHAR` + `CHECK` en vez de enums nativos de PostgreSQL (más simples con Flyway y JPA `@Enumerated(STRING)`). El esquema final de Foros quedó consolidado en `V1__init_schema.sql`; los tipos de código de materia y profesor replican los del catálogo (`VARCHAR(20)` y `VARCHAR(150)`).

### 3.1 Tablas

```
forum_subjects(                         -- materia canónica del foro
  code        VARCHAR(20) PK,
  name        VARCHAR(160) NOT NULL
)

forum_subject_codes(                    -- equivalencias: código del catálogo -> materia del foro
  code               VARCHAR(20) PK,    -- coincide con academic_subjects.code / academic_subject_courses.subject_code
  forum_subject_code VARCHAR(20) NOT NULL FK -> forum_subjects(code)
)                                       -- sin FK a academic_subjects: su PK es compuesta y el catálogo se carga en runtime

professorships(
  id          BIGSERIAL PK,
  subject_code VARCHAR(20) NOT NULL FK -> forum_subjects(code),
  name        VARCHAR(120) NOT NULL,      -- ej. "Curso Fontela"
  UNIQUE (subject_code, name),
  UNIQUE (id, subject_code)               -- habilita FKs compuestas
)

professorship_professors(
  professorship_id BIGINT NOT NULL FK -> professorships(id) ON DELETE CASCADE,
  professor_name   VARCHAR(150) NOT NULL,
  PRIMARY KEY (professorship_id, professor_name)
)

topics(
  id          BIGSERIAL PK,
  subject_code VARCHAR(20) NOT NULL FK -> forum_subjects(code),
  name        VARCHAR(120) NOT NULL,
  position    INT NOT NULL DEFAULT 0,
  UNIQUE (subject_code, name),
  UNIQUE (id, subject_code)
)

posts(
  id              BIGSERIAL PK,
  author_id       BIGINT NOT NULL FK -> users(id) ON DELETE CASCADE,
  type            VARCHAR(10) NOT NULL,   -- QUESTION | MATERIAL
  subject_code    VARCHAR(20) NOT NULL,
  professorship_id BIGINT NULL,
  topic_id        BIGINT NOT NULL,
  title           VARCHAR(200) NOT NULL,
  body            TEXT NOT NULL,
  material_kind   VARCHAR(20) NULL,       -- APUNTE | EJERCICIO_RESUELTO | RESUMEN | OTRO
  created_at      TIMESTAMPTZ NOT NULL DEFAULT now(),
  FOREIGN KEY (professorship_id, subject_code) REFERENCES professorships(id, subject_code),
  FOREIGN KEY (topic_id, subject_code)         REFERENCES topics(id, subject_code),
  CHECK (type IN ('QUESTION','MATERIAL')),
  CHECK (type <> 'QUESTION' OR (professorship_id IS NOT NULL AND material_kind IS NULL)),
  CHECK (type <> 'MATERIAL' OR material_kind IN ('APUNTE','EJERCICIO_RESUELTO','RESUMEN','OTRO')),
  CHECK (btrim(title) <> ''),
  CHECK (btrim(body) <> '' AND char_length(body) <= 4000)
)

post_links(                             -- solo links en el MVP
  id           BIGSERIAL PK,
  post_id      BIGINT NOT NULL FK -> posts(id) ON DELETE CASCADE,
  url          VARCHAR(2048) NOT NULL,
  created_at   TIMESTAMPTZ NOT NULL DEFAULT now(),
  CHECK (url ~* '^https?://')
)                                       -- si más adelante hay almacenamiento, se agrega una tabla de archivos aparte

comments(
  id         BIGSERIAL PK,
  post_id    BIGINT NOT NULL FK -> posts(id) ON DELETE CASCADE,
  author_id  BIGINT NOT NULL FK -> users(id) ON DELETE CASCADE,
  body       TEXT NOT NULL,
  created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  CHECK (btrim(body) <> '' AND char_length(body) <= 2000)
)

material_ratings(
  post_id    BIGINT NOT NULL FK -> posts(id) ON DELETE CASCADE,
  user_id    BIGINT NOT NULL FK -> users(id) ON DELETE CASCADE,
  created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  PRIMARY KEY (post_id, user_id)
)

notifications(
  id         BIGSERIAL PK,
  user_id    BIGINT NOT NULL FK -> users(id) ON DELETE CASCADE,   -- destinatario
  type       VARCHAR(30) NOT NULL,                                 -- POST_COMMENTED
  actor_id   BIGINT NOT NULL FK -> users(id) ON DELETE CASCADE,
  post_id    BIGINT NOT NULL FK -> posts(id) ON DELETE CASCADE,
  comment_id BIGINT NOT NULL FK -> comments(id) ON DELETE CASCADE,
  read_at    TIMESTAMPTZ NULL,
  created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  CHECK (type IN ('POST_COMMENTED'))
)
```

### 3.2 Índices

- `posts (subject_code, professorship_id, topic_id, created_at DESC)`: listado de un foro con filtro de tema.
- `posts (subject_code, topic_id, type, created_at DESC)`: contenido relacionado y filtro por tipo.
- `comments (post_id, created_at)`
- `notifications (user_id, created_at DESC)` y parcial `notifications (user_id) WHERE read_at IS NULL` para el contador.
- `post_links (post_id)`
- Índices en las FKs restantes (convención del repo): `posts (author_id)`, `comments (author_id)`, `material_ratings (user_id)`, `notifications (actor_id)`, `notifications (post_id)`, `notifications (comment_id)`, `forum_subject_codes (forum_subject_code)`, `professorships (subject_code)`, `topics (subject_code)`.

### 3.3 Reglas de integridad y dónde se validan

| Regla | Dónde |
|---|---|
| `topic` y `professorship` pertenecen a la misma materia que el post | **BDD** (FKs compuestas). Con `MATCH SIMPLE`, un `professorship_id` nulo (material general) no se verifica, que es lo deseado |
| Consulta exige cátedra; material exige clasificación; consulta no tiene clasificación | **BDD** (CHECK) y servicio (mensaje claro al usuario) |
| Título/cuerpo/comentario no vacíos y con largo máximo | **BDD** (CHECK), DTO (`@NotBlank`, `@Size`) y frontend (`maxLength`). Mismos límites en los tres |
| Links solo `http`/`https`, máximo 2048 caracteres | **BDD** (CHECK), DTO y frontend |
| Material tiene al menos 1 link y máximo 5, sin repetidos; la consulta no tiene links | **Servicio** (regla multi-fila, no expresable con CHECK) |
| Una persona valora una sola vez cada material | **BDD** (PK compuesta) |
| Solo se valoran posts `MATERIAL` y no los propios | **Servicio** + tests de integración (no se usa trigger: oculta lógica) |
| No hay notificación si quien comenta es el autor del post | **Servicio** |
| Comentario y notificación se crean atómicamente | **Servicio** (`@Transactional`) |

### 3.4 Datos iniciales: fuera de alcance

Este plan **no incluye la carga de datos** de `forum_subjects`, `forum_subject_codes`, `professorships`, `professorship_professors` ni `topics`. Las tablas se crean vacías con la migración de T1, y los tests de integración crean sus propios datos (T2).

Lo que se deja resuelto para cuando se cargue la información:

- Las tablas y constraints no cambian: solo se insertan filas.
- La carga debe ser **idempotente** (upsert por clave natural) y cargar, por materia: su fila canónica en `forum_subjects`, todos los códigos del catálogo que le corresponden en `forum_subject_codes` (incluido el canónico), sus cátedras con profesores y sus temas.
- Un nombre de cátedra sigue la forma `"Curso " + apellido del profesor principal` (como en el diseño).
- Hasta que exista esa carga, no se podrá publicar en un entorno real: sin materia, cátedra y tema no hay dónde publicar, y la lista de foros muestra el estado vacío.

---

## 4. Contrato de API

Reglas generales para **todos** los endpoints de foros:

- Prefijo `/api/forums`. Requieren sesión válida **y onboarding completo** (si no, 401 sin sesión y 403 sin onboarding, según el comportamiento actual del resto de la API [VERIFICAR]).
- Toda mutación (`POST`, `PUT`, `PATCH`, `DELETE`) exige CSRF (`X-XSRF-TOKEN`).
- Errores de validación: `422` con `{errors:[{field,message}]}` (o `400` si el repo ya usa ese código para validaciones; **[VERIFICAR]** y mantener lo existente).
- Fechas en ISO-8601 UTC. Autor siempre como `{id, name, avatar_url}` (de `personal_data` con `LEFT JOIN`; si no hay nombre, `name = "Estudiante"`).
- Paginación: `page` (0 o 1 según convención existente [VERIFICAR]), `size` (default 20, máx 50). Respuesta `{items, page, size, total_elements, total_pages}`.

### 4.1 Catálogos y foros

| Método | Ruta | Respuesta | Errores |
|---|---|---|---|
| GET | `/subjects` | `[{code, name}]` (solo `forum_subjects`) | 401, 403 |
| GET | `/subjects/{code}/professorships` | `[{id, name, professors:[...]}]` | 401, 403, 404 |
| GET | `/subjects/{code}/topics` | `[{id, name}]` ordenados por `position` | 401, 403, 404 |
| GET | `/professorships` | `{mine:[ForumDto], others:[ForumDto]}`; `ForumDto = {id, name, subject:{code,name}, professors:[...], posts_count}`. Sin paginación (tamaño acotado) | 401, 403 |

`mine` incluye las cátedras de las materias del foro a las que apunta, vía `forum_subject_codes`, algún `academic_subject_courses.subject_code` del usuario con `state = 'IN_PROGRESS'` (sin filtrar por carrera ni plan). El resto va en `others`. Un usuario sin materias en curso ve todo en `others`. Una materia del catálogo sin equivalencia no tiene foro.

### 4.2 Publicaciones

| Método | Ruta | Request | Respuesta | Errores |
|---|---|---|---|---|
| GET | `/posts` | query: `subject_code` (obligatorio), `professorship_id?`, `topic_id?`, `type?` (QUESTION/MATERIAL), `material_kind?`, `page`, `size` | página de `PostSummaryDto` | 401, 403, 404 (materia/cátedra), 422 (parámetros) |
| GET | `/posts/{id}` | | `PostDetailDto` | 401, 403, 404 |
| POST | `/posts/questions` | JSON `{subject_code, professorship_id, topic_id, title, body}` | 201 `PostDetailDto` | 401, 403, 404 (referencias), 422 |
| POST | `/posts/materials` | JSON `{subject_code, professorship_id?, topic_id, title, body, material_kind, links:[url]}` | 201 `PostDetailDto` | 401, 403, 404 (referencias), 422 |

- `professorship_id` en `GET /posts`: devuelve las publicaciones de esa cátedra **más** el material general (sin cátedra) de la misma materia. Sin `professorship_id`, devuelve toda la materia.
- `PostSummaryDto`: `{id, type, title, excerpt, author, created_at, subject, professorship|null, topic, material_kind|null, comments_count, ratings_count|null, rated_by_me|null}`.
- `PostDetailDto`: lo anterior más `body`, `links:[{id, url}]`.
- Referencias inconsistentes (tema o cátedra de otra materia): `422` con campo y mensaje (el BDD lo bloquearía, pero el servicio responde antes con un error claro).

### 4.3 Comentarios

| Método | Ruta | Request | Respuesta | Errores |
|---|---|---|---|---|
| GET | `/posts/{id}/comments` | | `[CommentDto]` ordenados por `created_at ASC` (sin paginación; ver riesgos) | 401, 403, 404 |
| POST | `/posts/{id}/comments` | `{body}` | 201 `CommentDto {id, author, body, created_at, can_delete}` | 401, 403, 404, 422 |
| DELETE | `/posts/{id}/comments/{commentId}` | | 204 | 401, 403 (no es el autor), 404 |

### 4.4 Valoración y relacionados

| Método | Ruta | Respuesta | Errores |
|---|---|---|---|
| PUT | `/posts/{id}/rating` | 200 `{rated_by_me:true, total}` (idempotente) | 401, 403 (material propio), 404, 422 (no es MATERIAL) |
| DELETE | `/posts/{id}/rating` | 200 `{rated_by_me:false, total}` (idempotente) | 401, 404 |
| GET | `/posts/{id}/related` | `[PostSummaryDto]` (máx. 3, solo MATERIAL, excluye el propio) | 401, 403, 404 |

### 4.5 Notificaciones

| Método | Ruta | Respuesta | Errores |
|---|---|---|---|
| GET | `/notifications` | página de `{id, type, actor, post:{id,title}, read, created_at}`, más recientes primero | 401, 403 |
| GET | `/notifications/unread-count` | `{count}` | 401, 403 |
| PATCH | `/notifications/{id}` | 200 (marca leída; idempotente) | 401, 403 (no es del usuario), 404 |

---

## 5. Seguridad y links

- **XSS:** React escapa por defecto. Prohibido `dangerouslySetInnerHTML`; el contenido de usuario se renderiza como texto plano. No hay markdown en el MVP.
- **Links:** solo `http://` y `https://` (se rechazan `javascript:`, `data:`, `ftp:` y similares), máximo 2048 caracteres, validados en servicio, DTO, frontend y BDD. Máximo 5 por material, sin repetidos. Se muestran con el dominio visible, `target="_blank"` y `rel="noopener noreferrer nofollow"`.
- **Sin archivos:** no hay subida ni descarga de archivos en el MVP (no hay almacenamiento persistente). Cuando exista, se agrega como feature aparte con su validación de contenido, límites y política de descarga.
- **Autorización de contenido:** cualquier estudiante con onboarding completo lee todo y publica en cualquier foro (supuesto 1.3).
- **Anti-spam:** fuera de alcance del MVP; ver riesgos.

---

## 6. Diseño de frontend

### 6.0 Lineamientos de diseño (minimalista, alineado al frontend existente)

No existe un diseño del foro: se crea. **Debe salir del lenguaje visual que ya tiene la app**, no de la captura compartida, que solo sirve como referencia de estructura (título, buscador, secciones, tarjetas de una línea).

- **Reutilizar, no inventar:** tokens existentes (colores, tipografía, espaciados, radios, sombras), componentes de UI existentes (botones, inputs, selects, tarjetas, badges, avatar, estados vacíos, toasts, diálogos de confirmación) y el modo oscuro si la app lo soporta. Sin librerías de UI ni de íconos nuevas, y sin tokens nuevos salvo que se justifique en el plan.
- **Minimalismo:** una sola columna de contenido; listas de tarjetas simples con título y una línea de metadatos en gris; sin imágenes ni decoración; la jerarquía se logra con tipografía y espacio, no con color. Un único color de acento, reservado a las acciones principales.
- **Consulta vs. material:** se distinguen con una etiqueta de texto neutra ("Consulta", "Material · Resumen"), no con íconos ni colores propios.
- **Acciones primarias visibles:** "Nueva consulta" y "Compartir material" en el foro; "Comentar" en el detalle; "Útil" en el material. Acciones destructivas ("Eliminar") discretas y con confirmación.
- **Estados:** toda pantalla define cargando, vacío (una frase y, si aplica, una acción), error de red y sin permisos. Hoy, sin datos cargados, la lista de foros muestra el estado vacío.
- **Responsive y accesibilidad:** mismo comportamiento que el resto de la app; labels asociados, foco visible, contraste suficiente y uso completo por teclado.

Bocetos de referencia (se ajustan a los componentes reales en T0):

```
/foros
  Foros
  Todos los foros de cátedra
  [ Buscar foro, materia o profesor…        ]
  TUS CURSOS
  ┌───────────────────────────────────────┐
  │ Curso Fontela                       → │
  │ Algoritmos y Estructuras de Datos I   │
  │ · Prof. Pablo Fontela                 │
  └───────────────────────────────────────┘
  OTROS FOROS
  ┌ … ┐

/foros/c/:id
  ← Foros
  Curso Fontela
  Algoritmos y Estructuras de Datos I · Prof. Pablo Fontela
  [Nueva consulta] [Compartir material]
  Tema [Todos ▾]  Tipo [Todos ▾]  Clasificación [Todas ▾]
  ─────────────────────────────────────────
  Consulta
  ¿Cómo funciona la recursión de cola?
  Ana P. · hace 2 h · Recursión · 3 comentarios
  ─────────────────────────────────────────
  Material · Resumen
  Resumen de TDA
  Luis G. · 12 oct · TDA · 5 útiles

/foros/p/:id
  ← Curso Fontela
  Consulta · Recursión
  ¿Cómo funciona la recursión de cola?
  Ana P. · 29 oct 2026
  Cuerpo de la consulta…
  (material) Links: dominio.com/apunte      [Útil · 5]
  Contenido relacionado
    Resumen de recursión · Luis G.
  Comentarios (2)
    Luis G. · hace 1 h                      Eliminar (solo propios)
    Texto del comentario…
  [ Escribí un comentario…            ] [Comentar]
```

Formularios: campos apilados en una columna (materia, cátedra, tema, título, descripción; en material, además clasificación y links con "Agregar link"), errores debajo de cada campo y botón primario al final. La bandeja de notificaciones es una lista simple; las no leídas se distinguen por peso tipográfico y un indicador discreto.

### 6.1 Rutas (todas bajo la guarda de sesión + onboarding completo)

| Ruta | Pantalla |
|---|---|
| `/foros` | Lista de foros: título "Foros", buscador, sección **Tus cursos** y **Otros foros**, tarjetas por cátedra (nombre, materia, profesor). Filtro del buscador del lado cliente |
| `/foros/c/:professorshipId` | Foro de una cátedra: listado de publicaciones (consultas y material, incluye material general de la materia), filtros por tema, tipo y clasificación, paginación, estado vacío, botones "Nueva consulta" y "Compartir material" |
| `/foros/m/:subjectCode` | Vista de materia: todas las publicaciones de la materia (todas las cátedras y material general) |
| `/foros/p/:postId` | Detalle de publicación: autor (nombre y avatar), fecha, contenido, links, comentarios, valoración (material) y contenido relacionado (consulta) |
| `/foros/notificaciones` | Bandeja de notificaciones |

El ítem **Foros** del sidebar deja de estar deshabilitado y navega a `/foros`, con un badge de notificaciones no leídas.

### 6.2 Comportamiento transversal

- Tras cada mutación exitosa se **refetchea** (o invalida) la query afectada: lista de publicaciones, comentarios, contador. Sin polling ni websocket. El contador de no leídas se recarga al navegar.
- Formularios: selectores en cascada materia → cátedra → tema (al entrar desde un foro de cátedra, materia y cátedra vienen preseleccionadas). Validación con `trim` y `maxLength` idénticos a los del backend. Error por campo y mensaje general. Botón deshabilitado mientras se envía.
- El estado "ya valoré" y el total vienen de la API (`rated_by_me`, `ratings_count`), no de almacenamiento local.
- Estados obligatorios en cada pantalla: cargando, vacío, error de red, error 401/403 (redirigir según el patrón existente).

---

## 7. Tasks

Orden: verificación → base común → lectura (backend y luego frontend) → escritura por HU → documentación. Ninguna task de frontend depende de un endpoint creado en una task posterior. Las rutas de archivos son orientativas: **ajustar a la estructura real del repo**.

Cada task incluye: descripción, archivos, criterios que cubre, tests y qué documentación actualiza.

### T0 — Verificación previa (sin código de producción)

- **Descripción:** Confirmar en el repo: (a) archivos Flyway actuales (`V1__init_schema.sql` y posteriores) y convención de nombre para `V2`; (b) infraestructura de tests y ejemplos a copiar; (c) códigos de estado HTTP, formato de errores y esquema de paginación vigentes; (d) cómo se aplica la guarda de onboarding en la API y el frontend; (e) si todo usuario con onboarding completo tiene fila en `personal_data` y cuántos tienen nombre nulo; (f) convención de DTOs, mapeo de entidades y organización por feature para ubicar el nuevo módulo `forum`; (g) **inventario del frontend:** tokens de diseño, componentes de UI reutilizables, layout de páginas, cliente HTTP, manejo de CSRF, librería de estado/fetching, runner de tests y soporte de modo oscuro.
- **Entregable:** una sección "Resultados de T0" en este documento, con consultas usadas, resultados resumidos y los ajustes al diseño, más una **especificación de UI minimalista** (wireframes en texto de cada pantalla con los componentes reales a reutilizar, siguiendo 6.0). **No continuar con T1 ni con las tasks de frontend sin que el usuario valide estos resultados y la especificación de UI.**
- **Criterios:** ninguno (infraestructura).
- **Docs:** ninguna.

### T1 — Migración del esquema de foros

- **Descripción:** Crear todas las tablas, constraints e índices de la sección 3, incluida `notifications`.
- **Archivos:** el esquema final se integró en `V1__init_schema.sql`, siguiendo la
  convención de squash del repositorio. `V2__init_data.sql` conserva los datos
  iniciales y ajustes del catálogo.
- **Criterios:** ninguno directo; habilita todo.
- **Tests (Testcontainers + Flyway):** la migración aplica sobre un esquema existente; los CHECK rechazan filas inválidas (título vacío, QUESTION sin cátedra, MATERIAL sin clasificación, link que no empieza con http(s)); las FKs compuestas rechazan un tema o cátedra de otra materia; la PK de `material_ratings` rechaza duplicados; `ON DELETE CASCADE` desde `comments` a `notifications`.
- **Docs:** `docs/bdd.md`: nueva sección "Foros" con las tablas numeradas desde la 24 (formato Columna/Tipo/Constraints/Descripción), y actualizar "Resumen de Relaciones", "Índices Principales" y "Notas de Evolución" (nueva entrada para esta migración).

### T2 — Fixtures de test del foro (sin carga de datos de producción)

- **Descripción:** Crear utilidades de test (builders o helpers) que inserten usuarios con `personal_data`, materias del foro con sus equivalencias de código, cátedras con profesores, temas, y filas de `academic_subject_courses` en estado `IN_PROGRESS`. Se usan en todos los tests de integración de las tasks siguientes. No se agrega ningún seed en la aplicación.
- **Archivos:** clases de soporte en el árbol de tests, siguiendo la infraestructura existente (T0).
- **Criterios:** ninguno (infraestructura).
- **Tests:** un test de humo que cree el conjunto de datos y verifique que las FKs compuestas lo aceptan.
- **Docs:** ninguna.

### T3 — Dominio y configuración base (backend)

- **Descripción:** Entidades JPA y repositorios (`ForumSubject`, `ForumSubjectCode`, `Professorship`, `Topic`, `Post`, `PostLink`, `Comment`, `MaterialRating`, `Notification`); enums `PostType`, `MaterialKind`; propiedades de configuración (límites de largo y cantidad de links).
- **Archivos:** capas `domain`/`infrastructure` del feature `forum`; `application.yml`.
- **Criterios:** ninguno directo.
- **Tests:** arranque de contexto con `ddl-auto: validate` sobre el esquema migrado; tests de repositorio básicos.
- **Docs:** ninguna adicional.

### T4 — Backend de lectura: catálogos y lista de foros

- **Descripción:** `GET /subjects`, `/subjects/{code}/professorships`, `/subjects/{code}/topics`, `/professorships` (con la lógica de "Tus cursos").
- **Criterios:** habilita HU14-CA2/CA3 (selectores) y la pantalla de foros.
- **Tests de integración:** 401 sin sesión, 403 sin onboarding, 404 de materia inexistente, separación `mine`/`others` con usuario con y sin materias en curso, usuario sin perfil académico.
- **Docs:** `docs/API.md` (endpoints 4.1).

### T5 — Frontend de lectura: ruta, sidebar y lista de foros

- **Descripción:** Ruta `/foros` bajo la guarda existente, `ForosPage`, habilitar el ítem del sidebar, tarjetas por cátedra, secciones "Tus cursos" / "Otros foros", buscador del lado cliente, estados cargando/vacío/error (mientras no haya datos cargados, la pantalla muestra el estado vacío). Cliente de API de foros y tipos TypeScript alineados con los DTOs.
- **Criterios:** habilita HU14-CA7 (estado vacío del listado).
- **Tests (RTL):** la ruta redirige sin sesión/onboarding; el ítem del sidebar navega; render de ambas secciones; el buscador filtra por materia, cátedra y profesor sin tildes ni mayúsculas; estados vacío y error.
- **Docs:** ninguna.

### T6 — Backend de lectura: publicaciones

- **Descripción:** `GET /posts` (con filtros y semántica de material general), `GET /posts/{id}`, `GET /posts/{id}/comments`; DTOs con autor (join a `personal_data`), contadores y `rated_by_me`.
- **Criterios:** HU14-CA5 (autor y fecha), HU14-CA6 (acceso), HU17-CA5 (filtro por clasificación y tipo).
- **Tests:** 401/403/404; filtros por tema, tipo y clasificación; el foro de una cátedra incluye material general de la materia pero no publicaciones de otras cátedras; paginación y orden `created_at DESC`; N+1 controlado (verificar cantidad de queries).
- **Docs:** `docs/API.md` (4.2 lecturas y 4.3 `GET`).

### T7 — Frontend de lectura: foro de cátedra, vista de materia y detalle

- **Descripción:** Rutas `/foros/c/:id`, `/foros/m/:code`, `/foros/p/:id`; listado con filtros (tema, tipo, clasificación), paginación y estado vacío con llamada a la acción; detalle con autor, avatar, fecha, links y lista de comentarios (solo lectura por ahora).
- **Criterios:** HU14-CA5, HU14-CA6, HU14-CA7, HU17-CA5 (parte de lectura).
- **Tests:** render de listado y detalle; filtros; paginación; estado vacío; error 404 del detalle.
- **Docs:** ninguna.

### T8 — HU14 backend: publicar consulta

- **Descripción:** `POST /posts/questions`, validaciones de la sección 3.3, errores por campo.
- **Criterios:** HU14-CA1, HU14-CA2, HU14-CA3, HU14-CA4.
- **Tests de integración:** 401; 403 sin onboarding; 422 por cada campo faltante; título/descripción de solo espacios; largos máximos; tema o cátedra de otra materia; 404 de referencias inexistentes; 201 con autor y fecha; no se crea fila ante error.
- **Docs:** `docs/API.md` (4.2 `POST /posts/questions`).

### T9 — HU14 frontend: formulario de consulta

- **Descripción:** Formulario con selectores en cascada, validación idéntica al backend, error por campo, preselección desde el foro, redirección al detalle al publicar y refetch del listado.
- **Criterios:** HU14-CA2, HU14-CA3, HU14-CA4, HU14-CA5.
- **Tests:** envío bloqueado con campos vacíos o solo espacios; cascada limpia tema/cátedra al cambiar de materia; error de API mapeado a campos; éxito redirige y el listado muestra la consulta sin recarga manual.
- **Docs:** ninguna.

### T10 — HU15 backend: comentar y notificar

- **Descripción:** `POST` y `DELETE` de comentarios; en la misma transacción, crear la notificación si el comentador no es el autor del post.
- **Criterios:** HU15-CA1, HU15-CA2, HU15-CA3 (dato), HU15-CA4 (backend), HU15-CA5 (creación), HU15-CA6, HU15-CA7, HU15-CA8.
- **Tests de integración:** 401/403/404; 422 comentario vacío/solo espacios/largo excedido; 201 con autor y fecha; borrar comentario ajeno → 403; borrar el propio → 204 y se elimina su notificación (cascade); no hay notificación al comentar el propio post; **atomicidad**: forzar fallo al crear la notificación y verificar que el comentario tampoco queda.
- **Docs:** `docs/API.md` (4.3 `POST`/`DELETE`).

### T11 — HU15 backend: notificaciones

- **Descripción:** `GET /notifications`, `GET /notifications/unread-count`, `PATCH /notifications/{id}`.
- **Criterios:** HU15-CA5 (lectura y estado leída/no leída).
- **Tests:** solo se listan las propias; orden descendente; paginación; contador correcto; marcar leída es idempotente; marcar la notificación de otro usuario → 403.
- **Docs:** `docs/API.md` (4.5).

### T12 — HU15 frontend: comentarios y bandeja

- **Descripción:** Formulario de comentario (botón deshabilitado si está vacío), lista cronológica con autor y fecha, botón "Eliminar" solo para el autor con confirmación, bandeja `/foros/notificaciones` (marca como leída al abrir y navega al post) y badge en el sidebar.
- **Criterios:** HU15-CA2, HU15-CA3, HU15-CA4, HU15-CA5.
- **Tests:** comentario vacío bloqueado; el comentario aparece tras publicar; el botón eliminar no se muestra a no autores; confirmación y refetch al eliminar; badge refleja el contador y se actualiza al navegar; bandeja marca leída.
- **Docs:** ninguna.

### T13 — HU17 backend: compartir material

- **Descripción:** `POST /posts/materials` (JSON) con las validaciones de la sección 3.3: cátedra opcional, tema y clasificación obligatorios, y entre 1 y 5 links `http(s)` sin repetidos.
- **Criterios:** HU17-CA1, HU17-CA2, HU17-CA3, HU17-CA4.
- **Tests de integración:** 401/403; sin links → 422; más de 5 → 422; links repetidos → 422; esquema no permitido (`javascript:`, `data:`, `ftp:`) → 422; URL de más de 2048 caracteres → 422; material sin cátedra válido; tema o cátedra de otra materia → 422; clasificación inválida → 422; 201 con autor, fecha y links; no se crea ninguna fila ante un error.
- **Docs:** `docs/API.md` (4.2 material) y `docs/bdd.md` (`post_links`).

### T14 — HU17 backend: valoración y contenido relacionado

- **Descripción:** `PUT`/`DELETE /posts/{id}/rating`; `GET /posts/{id}/related` con el orden de D9.
- **Criterios:** HU17-CA6, HU17-CA7.
- **Tests:** valorar es idempotente (dos `PUT` = un voto); retirar es idempotente; material propio → 403; post de tipo QUESTION → 422; concurrencia de dos `PUT` simultáneos sin error 500; relacionados: máximo 3, misma materia y tema, prioriza misma cátedra, luego material general, luego otras; excluye el propio; solo MATERIAL.
- **Docs:** `docs/API.md` (4.4).

### T15 — HU17 frontend: material, valoración y relacionados

- **Descripción:** Formulario de material (cátedra opcional, clasificación, lista de links con "Agregar link" y quitar, máximo 5), tarjetas diferenciadas de las consultas por etiqueta de texto, filtro por clasificación, botón "Útil" con estado desde la API, sección "Contenido relacionado" en el detalle de una consulta, y links mostrados con dominio y apertura segura en pestaña nueva. Sigue la especificación de UI aprobada en T0.
- **Criterios:** HU17-CA2, HU17-CA3, HU17-CA4, HU17-CA5, HU17-CA6, HU17-CA7.
- **Tests:** envío bloqueado sin links; link inválido o repetido rechazado en el cliente; no se puede superar el máximo de 5; la valoración se alterna y actualiza el total; el botón no aparece en material propio; el filtro por clasificación funciona; los relacionados se muestran solo en consultas.
- **Docs:** ninguna.

### T16 — Verificación final de documentación y trazabilidad

- **Descripción:** Revisar que `docs/bdd.md`, el diagrama ER y `docs/API.md` reflejen exactamente lo implementado; completar lo faltante; revisar Swagger/OpenAPI; completar la matriz de la sección 8 con tests reales; ejecutar la suite completa.
- **Criterios:** todos (verificación).
- **Docs:** `docs/bdd.md` (formato existente), `docs/API.md`, este ADR (estado "Implementado") y el **diagrama ER**: regenerarlo, porque el actual todavía muestra `subjects` y `study_plans`, eliminadas en el Sprint 4. [VERIFICAR dónde vive el archivo del diagrama]

---

## 8. Matriz de trazabilidad

| Criterio | Tasks | Verificación |
|---|---|---|
| HU14-CA1 (solo autenticado) | T8 | integración: 401/403 |
| HU14-CA2 (campos obligatorios, informar) | T8, T9 | integración 422 por campo; UI marca campos |
| HU14-CA3 (cátedra y tema de la materia) | T1, T8, T9 | FK compuesta; servicio 422; cascada en UI |
| HU14-CA4 (trim y largos) | T1, T8, T9 | CHECK; DTO; `maxLength` |
| HU14-CA5 (visible en el espacio, autor y fecha, sin recarga) | T6, T7, T9 | listado y refetch |
| HU14-CA6 (otros acceden y responden) | T6, T7, T10, T12 | detalle accesible; comentar |
| HU14-CA7 (estado vacío) | T5, T7 | UI estado vacío |
| HU15-CA1 (autenticado, post existente) | T10 | 401/403/404 |
| HU15-CA2 (no vacío) | T1, T10, T12 | CHECK; 422; botón deshabilitado |
| HU15-CA3 (asociado al post, autor y fecha) | T6, T10, T12 | lista cronológica |
| HU15-CA4 (autor elimina el suyo) | T10, T12 | 403 ajeno; botón solo autor; confirmación |
| HU15-CA5 (notificación al autor) | T10, T11, T12 | creación; lista; badge |
| HU15-CA6 (sin notificación propia) | T10 | integración |
| HU15-CA7 (notificación consistente al borrar) | T1, T10 | cascade |
| HU15-CA8 (atomicidad) | T10 | integración con fallo forzado |
| HU17-CA1 (autenticado) | T13 | 401/403 |
| HU17-CA2 (materia y tema obligatorios, cátedra opcional) | T1, T13, T15 | CHECK/FK; 422; UI |
| HU17-CA3 (clasificación) | T1, T13, T15 | CHECK; 422; selector |
| HU17-CA4 (título, descripción y al menos un link) | T13, T15 | validaciones; 422 por links |
| HU17-CA5 (integrado y filtrable en su contexto) | T6, T7, T15 | filtros; material general en foros |
| HU17-CA6 (valorar utilidad, una vez, retirar) | T14, T15 | idempotencia; propio 403 |
| HU17-CA7 (relacionado en consulta) | T14, T15 | orden y límite |

---

## 9. Estrategia de tests y Definition of Done

### 9.1 Tests

- **Migraciones y constraints:** Testcontainers PostgreSQL con Flyway real (infraestructura ya existente en el repo; copiar el patrón de `OnboardingPreferencesIntegrationTest`).
- **Backend integración:** `@SpringBootTest` + Testcontainers; autenticación y CSRF reales como en los tests existentes. Cubrir 401/403/404/422, atomicidad comentario + notificación e idempotencia de valoración.
- **Backend unitarios:** servicios de validación (reglas por tipo de publicación, links), orden de relacionados.
- **Frontend (Jest + RTL, o el runner existente):** formularios, validaciones, estados vacío/error/cargando, filtros, refetch tras mutación, visibilidad condicional de acciones.
- **Seguridad:** tests de que los links con esquemas peligrosos se rechazan y de que el contenido con HTML se renderiza como texto.

### 9.2 Definition of Done (por task)

- Criterios cubiertos según la matriz.
- Tests de la task pasando, y suite completa sin regresiones.
- Lint y build OK en backend y frontend.
- La pantalla y rutas existentes no se rompen.
- Documentación de la task actualizada (`docs/bdd.md` y/o `docs/API.md` según lo indicado).
- Nombres de campos, enums, límites y reglas idénticos entre BDD, DTOs y frontend.
- Al terminar la task se informa qué criterios quedaron cubiertos.

---

## 10. Riesgos, fuera de alcance y preguntas abiertas

### 10.1 Fuera de alcance del MVP

Carga de datos iniciales (materias del foro, equivalencias de códigos, cátedras y temas), archivos adjuntos e imágenes (requieren almacenamiento persistente), edición y borrado de publicaciones, moderación y reportes, respuestas anidadas, creación de temas por usuarios, búsqueda de texto en publicaciones, notificaciones en tiempo real, notificaciones por otros eventos (valoraciones, respuestas a comentarios), markdown y límite de frecuencia anti-spam.

### 10.2 Riesgos

- **Sin datos cargados, la funcionalidad no es usable de punta a punta:** al terminar este plan no habrá materias, cátedras ni temas en la BDD, así que no se podrá publicar hasta que se haga la carga. Los tests cubren el flujo con fixtures.
- **Códigos distintos entre planes:** la tabla `forum_subject_codes` requerirá mantenimiento al cargar datos y cuando se agreguen planes o materias.
- **Solo links:** el material depende de servicios externos y de que los links sigan vivos; sin archivos propios, un link roto deja el material sin contenido.
- **Comentarios sin paginación:** hilos largos degradan la pantalla; aceptable al inicio, a reevaluar.
- **Spam y abuso:** sin moderación ni límites de frecuencia, y cualquiera puede publicar en cualquier foro.
- **Nombres de autor incompletos:** `personal_data` tiene nombres opcionales; el fallback es "Estudiante".
- **Diseño nuevo:** sin un diseño previo, el riesgo es la inconsistencia visual; se mitiga con el inventario de componentes y la especificación de UI validada en T0.

### 10.3 Preguntas abiertas

No hay preguntas bloqueantes. Quedan diferidos, a decidir cuando corresponda:

1. Carga de datos iniciales (materias del foro, equivalencias de códigos entre planes, cátedras y profesores, temas) y quién la mantiene.
2. Almacenamiento persistente para permitir archivos adjuntos e imágenes en el futuro.
3. Los resultados de T0 pueden pedir ajustes al diseño (convenciones reales de migraciones, errores, paginación y componentes de UI).

---

**Nota:** este documento no incluye código de implementación. Esperar confirmación del usuario (y los resultados de T0) antes de iniciar T1.
