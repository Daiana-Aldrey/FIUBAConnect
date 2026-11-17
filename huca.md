# Informe de Revisión: Historias de Usuario y Criterios de Aceptación (hu.md)

**Fecha:** 16 de noviembre de 2026  
**Alcance:** Revisión estática de las 5 historias de usuario listadas en `hu.md` contra el código actual del monorepo (backend Spring Boot + frontend React/Vite).  
**Restricción:** Solo lectura de archivos. No se modificó ningún archivo.

---

## HU Nro 2 — Consultar mi actividad

**Descripción:** Como estudiante de Ingeniería Informática registrado, quiero consultar en un único lugar mi actividad e interacciones recientes dentro de FIUBA Connect, para revisar fácilmente qué ocurrió en mis publicaciones, matches y solicitudes.

| CA | Descripción | Estado | Evidencia en código |
|----|-------------|--------|---------------------|
| CA1 | El sistema muestra un historial de actividad relacionado con el usuario, ordenado de lo más reciente a lo más antiguo. | ✅ Parcial | `ActivityPage.tsx` consume `GET /api/activity?page=&size=` con paginación. No se leyó el backend de `/api/activity` para confirmar ordenamiento ni fuente de datos. |
| CA2 | La actividad incluye interacciones sobre contenido propio, como respuestas y comentarios recibidos. | ⚠️ No verificado | No se encontró en el backend leído un endpoint o servicio que consolide "actividad" de comentarios/respuestas recibidas. |
| CA3 | Se muestran eventos relacionados con matches de grupos de trabajo y cambios de comisión 1x1. | ⚠️ No verificado | Existen `exchange_requests` y `exchange_matches` en BD, pero no se confirmó que `/api/activity` los incluya. |
| CA4 | Se muestran cambios de estado de solicitudes realizadas por el estudiante. | ⚠️ No verificado | No se vio evidencia de trazabilidad de estados en una actividad unificada. |
| CA5 | Cada elemento identifica el tipo de actividad, la fecha y permite acceder al contenido, match o solicitud correspondiente. | ✅ Parcial | `ActivityItemDto` tiene `actionType`, `targetType`, `targetId`, `createdAt`. |
| CA6 | El usuario puede filtrar la actividad por tipo: contenido académico, matches y solicitudes. | ❌ No cumplido | `ActivityPage.tsx` no tiene filtros por tipo; solo paginación. |
| CA7 | Si no existe actividad reciente, se muestra un mensaje indicando que todavía no hay actividad para mostrar. | ✅ Cumplido | Muestra "Todavía no hay actividad" cuando `items.length === 0`. |

**Deficiencias técnicas observadas:**
- El endpoint `GET /api/activity` no fue leído en el backend, por lo que no se puede confirmar si consulta una tabla unificada o hace consultas dispersas.
- Si la actividad se arma en el backend mediante múltiples `UNION` o consultas separadas sobre `notifications`, `comments`, `exchange_requests`, etc., podría haber problemas de rendimiento (N+1 o múltiples viajes a BD).

---

## HU Nro 22 — Consultar puntos de interés en el mapa

**Descripción:** Como estudiante de Ingeniería Informática, quiero consultar los puntos de interés de la facultad en un mapa interactivo para ubicar aulas, laboratorios, departamentos y áreas de servicios dentro de las sedes de FIUBA.

| CA | Descripción | Estado | Evidencia en código |
|----|-------------|--------|---------------------|
| CA1 | Se visualiza el mapa interactivo con marcadores de los diferentes puntos de interés. | ❌ No cumplido | No se encontró librería de mapas (leaflet, Google Maps, etc.) ni componente de mapa interactivo en el frontend. |
| CA2 | Al seleccionar un departamento se despliega una ficha con nombre, piso, horario de atención. | ❌ No cumplido | La tabla `departments` en BD solo tiene `code` y `name`. No hay columnas para piso ni horario de atención. No hay endpoints de puntos de interés. |

**Deficiencias técnicas observadas:**
- No existe infraestructura de mapas ni datos geográficos en el modelo de datos.
- Las sedes (`campus`) existen en `preferences` y `course_sections`, pero no como puntos de interés con ficha detallada.

---

## HU Nro 26 — Comunicarse con una conexión

**Descripción:** Como estudiante conectado con otro usuario, quiero intercambiar mensajes privados con esa persona, para coordinar actividades académicas sin recibir contactos no deseados.

| CA | Descripción | Estado | Evidencia en código |
|----|-------------|--------|---------------------|
| CA1 | El chat solo se habilita cuando existe una conexión aceptada entre ambos estudiantes. | ⚠️ Parcial | `ChatPage.tsx` muestra `canReply` y deshabilita el input si no está conectado. No se verificó el backend que calcule `canReply` ni si bloquea envío sin conexión. |
| CA2 | Un usuario no conectado no puede iniciar una conversación privada. | ⚠️ No verificado | No se leyó el backend de `/api/connections` ni `/api/chat` para confirmar la restricción. |
| CA3 | Los usuarios conectados pueden enviar y recibir mensajes dentro de una conversación. | ✅ Parcial | `ChatPage.tsx` implementa envío (`sendMessage`), recepción y polling. |
| CA4 | Al recibir un nuevo mensaje, el destinatario recibe una notificación. | ⚠️ No verificado | No se confirmó si el backend dispara notificaciones al enviar mensaje. |
| CA5 | Las conversaciones muestran los mensajes ordenados cronológicamente. | ✅ Cumplido | `ChatPage.tsx` ordena mensajes por `createdAt` y muestra separadores de fecha. |
| CA6 | Si la conexión deja de estar activa, no pueden enviarse nuevos mensajes. | ⚠️ Parcial | El frontend deshabilita el input (`canReply = false`), pero no se verificó el bloqueo en el backend. |

**Deficiencias técnicas observadas:**
- **Polling agresivo:** `ChatPage.tsx` hace polling de mensajes cada **3.5 segundos** (`MESSAGES_POLL_MS`) y refresca conversaciones cada ~14 segundos. Si hay muchos usuarios abriendo chats, esto genera una tormenta de requests HTTP al backend (`GET /api/conversations/{id}/messages` cada 3.5s por pestaña abierta).
- No se leyó `backend/src/main/java/.../chat/...` para confirmar si el backend valida la conexión antes de permitir enviar mensajes.

---

## HU Nro 27 — Gestionar mi biblioteca personal

**Descripción:** Como estudiante de Ingeniería Informática registrado, quiero guardar y organizar recursos académicos en un espacio personal privado, para tener disponible en un único lugar el contenido que utilizo durante mi carrera.

| CA | Descripción | Estado | Evidencia en código |
|----|-------------|--------|---------------------|
| CA1 | El usuario puede guardar notas, enlaces, imágenes y documentos en su biblioteca personal. | ✅ Cumplido | `LibraryPage.tsx` soporta `NOTE`, `LINK`, `IMAGE`, `DOCUMENT` (`LibraryItemKind`). |
| CA2 | El contenido almacenado es privado y solo puede ser consultado por su propietario. | ⚠️ No verificado | No se leyó el backend de `/api/library` para confirmar aislamiento por usuario. |
| CA3 | El usuario puede agregar un título y etiquetas a los elementos guardados. | ✅ Parcial | `LibraryItemForm.tsx` permite título y etiquetas de materia/clasificación. No se vieron "etiquetas libres" tipo tags. |
| CA4 | El usuario puede organizar y buscar elementos de su biblioteca. | ✅ Cumplido | `LibraryPage.tsx` tiene búsqueda (`q`), filtros por origen, tipo, clasificación, materia y ordenamiento. |
| CA5 | El usuario puede editar o eliminar elementos propios. | ✅ Cumplido | `LibraryItemForm.tsx` (editar) y `deleteLibraryItem` (eliminar). |
| CA6 | El usuario puede guardar en su biblioteca contenido académico encontrado dentro de FIUBA Connect. | ✅ Cumplido | `SaveToLibraryButton.tsx` y `source_post` en `LibraryItem` (origen `COMMUNITY`). |
| CA7 | Si se guarda contenido proveniente de la comunidad, se mantiene una referencia a su publicación original. | ✅ Cumplido | `LibraryCard` muestra `source_post` con link a `/foros/p/${id}` si existe. |

**Deficiencias técnicas observadas:**
- El frontend llama a `GET /api/forums/subjects` en `LibraryPage.tsx` (línea 42) para poblar el selector de materias. Si se usa en cada carga de biblioteca, es un viaje extra a la BD que podría evitarse con caché o incluyendo los datos en la respuesta de la biblioteca.

---

## HU Nro 28 — Consultar el asistente académico

**Descripción:** Como estudiante de Ingeniería Informática, quiero realizar consultas en lenguaje natural al asistente de FIUBA Connect, para encontrar contenido y funcionalidades relevantes sin tener que navegar manualmente por toda la plataforma.

| CA | Descripción | Estado | Evidencia en código |
|----|-------------|--------|---------------------|
| CA1 | El usuario puede realizar consultas utilizando lenguaje natural. | ✅ Cumplido | `frontend/src/api/assistant.ts` llama a `POST /api/assistant/query`. Existe `AssistantWidget` y `AssistantApiError`. |
| CA2 | El asistente puede buscar contenido disponible dentro de FIUBA Connect, como publicaciones, materiales, materias y recursos académicos. | ✅ Parcial | Existe `CommunityGuideCard` y `CommunityGuideController` (backend). No se leyó el backend del asistente para confirmar alcance de búsqueda. |
| CA3 | Las respuestas permiten acceder al contenido de la plataforma utilizado o encontrado. | ✅ Parcial | `assistant.css` tiene estilos para `.assistant-ref` y `.assistant-source` (links a contenido). |
| CA4 | El asistente considera, cuando sea relevante, el contexto académico del estudiante para priorizar resultados. | ⚠️ No verificado | No se leyó el backend del asistente para confirmar si usa `academic_subject_courses`, `interests` o historial del usuario. |
| CA5 | Si no encuentra información suficiente dentro de la plataforma, debe indicarlo en lugar de presentar información inexistente como disponible. | ⚠️ No verificado | `AssistantApiError` existe, pero no se confirmó comportamiento de "no encontrado" vs alucinación. |
| CA6 | El asistente puede orientar al usuario hacia una funcionalidad de FIUBA Connect relacionada con su consulta. | ⚠️ No verificado | No se leyó el backend para confirmar sugerencias de navegación. |

**Deficiencias técnicas observadas:**
- No se leyó `backend/src/main/java/.../assistant/...` (si existe), por lo que no se puede confirmar la lógica de búsqueda ni el uso de contexto académico.
- `App.tsx` redirige `/asistente` a `/home` (línea 76), lo que sugiere que el asistente puede no estar como ruta independiente activa, aunque `AssistantWidget` está en `AppLayout`.

---



## Casos que hacen falta considerar (resumen)

1. **HU Nro 22 (mapa):** No iniciado. No hay mapa, ni puntos de interés, ni fichas de departamento con piso/horario.
2. **HU Nro 2 (actividad):** Falta confirmar backend de `/api/activity`. Falta filtro por tipo (CA6).
3. **HU Nro 26 (chat):** Falta confirmar bloqueo de backend para usuarios no conectados (CA2, CA6) y notificaciones al recibir mensaje (CA4).
4. **HU Nro 28 (asistente):** Falta leer backend del asistente para confirmar contexto académico (CA4), manejo de "no encontrado" (CA5) y orientación a funcionalidades (CA6).

---

## Recomendación de próximos pasos (sin tocar código todavía)

1. **Leer el backend de `/api/activity`, `/api/library`, `/api/chat`, `/api/connections` y `/api/assistant`** para confirmar qué criterios de aceptación están realmente implementados del lado del servidor.
2. **Priorizar HU Nro 22 (mapa)** como "no iniciado", ya que no hay evidencia de ninguna parte del sistema.
3. **Evaluar el impacto del split-brain de valoraciones** antes de seguir agregando funcionalidad de foros, ya que afecta la percepción del usuario (likes que no se reflejan).
4. **Revisar el rate limiting en memoria** de `ContentRatingService` (`ConcurrentHashMap`), que no escala si hay múltiples instancias del backend.

---

## Problemas en producción a arreglar

Lista de problemas detectados con checkbox para ir tildando a medida que se resuelven. Cada ítem incluye directorio, síntoma, causa, archivos involucrados y acción sugerida para que un agente pueda localizar y resolver el problema de forma focalizada.

### [ ] Cambio de comisión: no carga lista de materias ni comisiones en producción

- **Directorio:** `backend/src/main/java/ar/edu/uba/fiuba/connect/scheduler/infrastructure/OfferTextRunner.java`
- **Síntoma:** Al entrar a `/vida-universitaria/cambio-comision`, el `RequestForm` muestra "Sin materias disponibles" y los selects de comisión quedan vacíos.
- **Causa:** `OfferTextRunner` tiene anotación `@Profile("dev")`, por lo que solo ejecuta la carga de `oferta.txt` hacia `course_sections` en desarrollo. En producción la tabla `course_sections` queda vacía y `ExchangeService.load()` no encuentra secciones para devolver al frontend.
- **Archivos involucrados:**
  - `backend/src/main/java/ar/edu/uba/fiuba/connect/scheduler/infrastructure/OfferTextRunner.java`
  - `backend/src/main/java/ar/edu/uba/fiuba/connect/exchange/application/ExchangeService.java` (método `load`, filtra `course_sections` por período y materias del usuario)
  - `backend/src/main/resources/oferta.txt` (fuente de datos de comisiones)
  - `frontend/src/features/exchange/gateway.ts` (llama a `GET /api/exchange`)
  - `frontend/src/features/exchange/RequestForm.tsx` (renderiza select de materias y comisiones)
- **Acción:** Quitar o cambiar `@Profile("dev")` de `OfferTextRunner` para que corra en producción, o crear una migración Flyway que inserte `course_sections` directamente sin depender del parser de HTML.

### [ ] Like / Dislike tarda más de un segundo en impactar en el front

- **Directorio:** `backend/src/main/java/ar/edu/uba/fiuba/connect/forum/application/ContentRatingService.java`
- **Síntoma:** Al hacer clic en Like o Dislike de una publicación o comentario, el frontend tarda más de 1 segundo en reflejar el voto (contador y estado activo).
- **Causa:** `ContentRatingService.rateContent()` ejecuta entre 6 y 8 viajes a la base de datos por voto: (1) autenticación de usuario, (2) validación de existencia del contenido, (3) verificación de que no sea contenido propio, (4) búsqueda de voto existente del usuario, (5) escritura (INSERT/UPDATE/DELETE) en `content_ratings`, (6) y (7) dos consultas separadas `COUNT(*)` para likes y dislikes, más posiblemente (8) carga perezosa de la publicación asociada en comentarios. Además, `RatingButtons.tsx` puede disparar 2 requests HTTP extra por tarjeta cuando el padre no pasa `initialSummary`.
- **Archivos involucrados:**
  - `backend/src/main/java/ar/edu/uba/fiuba/connect/forum/application/ContentRatingService.java` (métodos `rateContent`, `getRatingSummary`, `validateContentEligible`, `validateNotOwnContent`)
  - `backend/src/main/java/ar/edu/uba/fiuba/connect/forum/api/ContentRatingController.java` (endpoints `POST`, `DELETE`, `GET /summary`, `GET /my-vote`)
  - `backend/src/main/java/ar/edu/uba/fiuba/connect/forum/infrastructure/ContentRatingRepository.java`
  - `frontend/src/components/forum/RatingButtons.tsx` (doble petición `summary` + `my-vote` sin `initialSummary`)
- **Acción:**
  1. Unificar los dos `COUNT(*)` de likes/dislikes en una sola consulta con `GROUP BY vote_type`.
  2. Reemplazar `SELECT` previo + `INSERT/UPDATE/DELETE` por un `INSERT ... ON CONFLICT (content_type, content_id, user_id) DO UPDATE` (upsert) en una sola escritura.
  3. Combinar validación de existencia del contenido y verificación de autor en una sola consulta que devuelva `id` y `author_id`.
  4. Anotar `@Transactional(readOnly = true)` en `getRatingSummary` y `getUserVote`.
  5. Implementar optimistic UI en `RatingButtons.tsx` para que el like se sienta inmediato aunque el backend tarde.

### [ ] Tablas de valoración divididas (Split-Brain): votos nuevos no se reflejan en listados ni ordenamiento

- **Directorio:** `backend/src/main/java/ar/edu/uba/fiuba/connect/forum/application/ContentRatingService.java` y `backend/src/main/java/ar/edu/uba/fiuba/connect/forum/api/ForumController.java`
- **Síntoma:** Un usuario hace Like/Dislike desde el front, el voto se guarda correctamente, pero al refrescar la lista de publicaciones o el detalle, el contador no se actualiza y el voto no impacta en el ordenamiento por "Mejor valorados".
- **Causa:** Existen **3 tablas de valoración** en la base de datos: `material_ratings`, `comment_ratings` y `content_ratings`. El servicio `ContentRatingService` y el endpoint `POST /api/forums/ratings` escriben exclusivamente en `content_ratings`, pero los listados del foro (`ForumController.getPosts`, `getPostById`, `getPostComments`) siguen leyendo de `material_ratings` y `comment_ratings`. Como resultado, los votos nuevos quedan "atrapados" en `content_ratings` y nunca aparecen en los contadores que muestra el front.
- **Cómo llegar al problema:**
  1. Buscar en la base de datos las tablas `material_ratings`, `comment_ratings` y `content_ratings`. Las tres existen.
  2. Abrir `ContentRatingService.rateContent()` y verificar que hace `ratingRepository.save(...)` en `content_ratings`.
  3. Abrir `ForumController.getPosts()` y verificar que las subqueries de `likes_count` y `dislikes_count` hacen `COUNT(*) FROM material_ratings` y `COUNT(*) FROM comment_ratings`, ignorando `content_ratings`.
  4. Confirmar que un voto nuevo insertado en `content_ratings` no modifica los conteos que devuelve `ForumController`.
- **Archivos involucrados:**
  - `backend/src/main/java/ar/edu/uba/fiuba/connect/forum/application/ContentRatingService.java` (método `rateContent`, escribe en `content_ratings`)
  - `backend/src/main/java/ar/edu/uba/fiuba/connect/forum/api/ContentRatingController.java` (endpoints `POST`, `DELETE`, `GET /summary`, `GET /my-vote`)
  - `backend/src/main/java/ar/edu/uba/fiuba/connect/forum/api/ForumController.java` (consultas de listado y detalle que leen de `material_ratings` / `comment_ratings`)
  - `backend/src/main/java/ar/edu/uba/fiuba/connect/forum/infrastructure/ContentRatingRepository.java`
  - `backend/src/main/resources/db/migration/V1__init_schema.sql` (crea las tablas viejas `material_ratings` y `comment_ratings`)
  - `backend/src/main/resources/db/migration/V3__material_vote_types.sql`, `V4__repair_material_vote_types.sql`, `V6__allow_links_without_protocol_and_comment_votes.sql` (migraciones intermedias de las tablas viejas)
  - `frontend/src/components/forum/RatingButtons.tsx` (envía votos a `POST /api/forums/ratings`)
- **Posibles soluciones (basado en rama arreglos-generales, commit 43b6a20):**
  1. Crear migración `V19__unify_posts_and_tags.sql`: crear tablas `tags` y `post_tags`; relajar columnas `topic_id`, `professorship_id`, `type`, `material_kind` en `posts` (quitar `NOT NULL`); eliminar CHECKs cruzados entre `type` y `material_kind`.
  2. Crear migración `V20__remove_legacy_rating_tables.sql`: eliminar FK de `content_ratings` a `rateable_content_types`; hacer `DROP TABLE IF EXISTS material_ratings CASCADE`, `DROP TABLE IF EXISTS comment_ratings CASCADE`, `DROP TABLE IF EXISTS rateable_content_types CASCADE`.
  3. Cambiar todas las consultas SQL en `ForumController` para que lean de `content_ratings` usando el filtro `(cr.content_type = 'POST_QUESTION' OR cr.content_type = 'POST_MATERIAL')` para publicaciones y `cr.content_type = 'COMMENT'` para comentarios.
  4. Cambiar `ContentRatingService.rateContent()` y `removeRating()` para usar `INSERT ... ON CONFLICT (content_type, content_id, user_id) DO UPDATE SET vote_type = EXCLUDED.vote_type` en lugar de `SELECT` + `INSERT/UPDATE/DELETE`.
  5. Cambiar `getRatingSummary()` y `voteCounts()` para usar una sola consulta con `COUNT(*) FILTER (WHERE vote_type = 'LIKE')` y `COUNT(*) FILTER (WHERE vote_type = 'DISLIKE')` en lugar de dos `COUNT` separados.
  6. Eliminar la dependencia de `ForumInteractionService` y el método `trackVote` en `ContentRatingService` (desacopla el grafo de recomendación del sistema de votación).

### [ ] Chat con polling agresivo genera carga constante en el backend

- **Directorio:** `frontend/src/pages/ChatPage.tsx`
- **Síntoma:** Mientras una conversación está abierta, el frontend consulta mensajes cada 3.5 segundos y conversaciones cada ~14 segundos, generando una tormenta de requests HTTP al backend incluso cuando el usuario no interactúa.
- **Causa:** `ChatPage.tsx` usa `setInterval` con `MESSAGES_POLL_MS = 3500` para `loadMessages` y `CONVERSATIONS_EVERY_TICKS = 4` para `loadConversations`, sin pausar adecuadamente cuando la pestaña está inactiva (solo revisa `document.hidden` dentro del tick, pero no detiene el intervalo).
- **Archivos involucrados:**
  - `frontend/src/pages/ChatPage.tsx` (líneas 13-15, 114-140)
- **Acción:** Reemplazar el polling por WebSockets o Server-Sent Events (SSE). Como alternativa inmediata, usar polling largo (long polling) o aumentar el intervalo y detenerlo completamente cuando `document.hidden` es true, reanudando solo en `visibilitychange` cuando vuelve a ser visible.

### [ ] Mezcla de JPA y JdbcTemplate en ForumController dificulta mantenimiento y optimización

- **Directorio:** `backend/src/main/java/ar/edu/uba/fiuba/connect/forum/api/ForumController.java`
- **Síntoma:** El controlador de foros tiene 842 líneas y actúa simultáneamente como Controller, Service y DAO, mezclando entidades JPA con queries SQL crudas (`JdbcTemplate`). Esto dificulta el mantenimiento y la optimización de consultas lentas.
- **Causa:** No existe separación de capas; la lógica de acceso a datos está embebida directamente en los métodos del controlador (`getPosts`, `getPostById`, `createQuestion`, `createMaterial`, etc.).
- **Archivos involucrados:**
  - `backend/src/main/java/ar/edu/uba/fiuba/connect/forum/api/ForumController.java`
  - `backend/src/main/java/ar/edu/uba/fiuba/connect/forum/application/` (capa de aplicación inexistente para foros)
  - `backend/src/main/java/ar/edu/uba/fiuba/connect/forum/infrastructure/` (repositorios JPA poco utilizados)
- **Acción:** Extraer las queries SQL de `JdbcTemplate` a una capa de `Service` dedicada o unificar todo bajo JPA (entidades + repositories). Reducir el tamaño del controlador delegando la lógica de acceso a datos en clases específicas.

### [ ] Migraciones con datos dummy se ejecutan en producción

- **Directorio:** `backend/src/main/resources/db/migration/`
- **Síntoma:** Flyway ejecuta `V8__seed_forum_dummy_data.sql` y `V9__seed_more_forum_dummy_data.sql` también en producción, insertando usuarios y publicaciones falsas (`seed-u1..u38`, `seed-voter-1..40`).
- **Causa:** Estas migraciones de seed no están condicionadas a un perfil de desarrollo y forman parte del historial versionado de Flyway que corre en todos los entornos.
- **Archivos involucrados:**
  - `backend/src/main/resources/db/migration/V8__seed_forum_dummy_data.sql`
  - `backend/src/main/resources/db/migration/V9__seed_more_forum_dummy_data.sql`
- **Acción:** Mover los datos dummy fuera de las migraciones de Flyway (ej. a un `CommandLineRunner` con `@Profile("dev")` o a un seed separado que solo se ejecute en entornos de desarrollo), para que no se inserten datos falsos en la base productiva.

