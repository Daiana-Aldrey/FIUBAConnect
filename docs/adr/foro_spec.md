1. Necesito implementar las historias de usuario 14, 15 y 17 de la plataforma (foros académicos). Todavía NO implementes nada: primero analizá y planificá.

   ## Contexto
   La pantalla "Foros" ya existe en el frontend: lista foros por cátedra ("Curso Fontela · Algoritmos y Estructuras de Datos I · Prof. Pablo Fontela"), separados en "Tus cursos" y "Otros foros", con buscador. La BDD usa Flyway (hay tablas como subjects, course_sections, section_professors, academic_periods, users, personal_data, academic_subject_courses, etc.).

   ## Historias de usuario y criterios de aceptación
   Cada criterio tiene un ID para referenciarlo en tasks y tests.

   ### HU14 – Publicar una consulta académica
   Como estudiante de Ingeniería Informática registrado, quiero publicar una consulta asociada a una materia, cátedra y tema, para resolver mis dudas y dejar el conocimiento disponible para otros.
   - HU14-CA1: Solo un usuario autenticado puede publicar; sin sesión válida se rechaza (401) y el frontend redirige o informa.
   - HU14-CA2: Materia, cátedra, tema, título y descripción son obligatorios. Si falta alguno, el backend responde 400/422 indicando qué campos fallan, el frontend marca esos campos y no se crea nada.
   - HU14-CA3: La cátedra y el tema deben pertenecer a la materia seleccionada; si no, se rechaza. En el formulario, las opciones de cátedra y tema dependen de la materia elegida.
   - HU14-CA4: Título y descripción se validan con trim (no solo espacios) y con largos máximos (a definir en el plan, idénticos en backend, BDD y frontend).
   - HU14-CA5: Al publicar correctamente, la consulta aparece en el foro de esa materia/cátedra/tema sin recargar manualmente, con autor (nombre y avatar) y fecha de creación.
   - HU14-CA6: Cualquier estudiante autenticado puede abrir el detalle de la consulta y comentarla (ver HU15).
   - HU14-CA7: Un foro sin consultas muestra un estado vacío con acción para publicar la primera.

   ### HU15 – Comentar una publicación de la comunidad
   Como estudiante registrado, quiero comentar una publicación para aportar información, preguntar o complementar el contenido.
   - HU15-CA1: Solo usuarios autenticados pueden comentar; la publicación debe existir (si no, 404).
   - HU15-CA2: No se permite comentario vacío ni solo espacios (backend, BDD y frontend); se informa al usuario y no se crea. Largo máximo definido en el plan.
   - HU15-CA3: El comentario creado aparece en la publicación correspondiente, ordenado cronológicamente, con autor y fecha.
   - HU15-CA4: Solo el autor puede eliminar su propio comentario; otro usuario recibe 403 y la UI no muestra la acción. Se pide confirmación antes de eliminar.
   - HU15-CA5: Cuando otro estudiante comenta, el autor de la publicación recibe una notificación (tipo, quién comentó, publicación asociada, fecha, leída/no leída).
   - HU15-CA6: No se genera notificación si el autor comenta su propia publicación.
   - HU15-CA7: Si se elimina el comentario, la notificación asociada deja de apuntar a contenido inexistente (definir comportamiento en el plan).
   - HU15-CA8: La creación del comentario y de la notificación es atómica (misma transacción).

   ### HU17 – Compartir material académico
   Como estudiante de Ingeniería Informática, quiero compartir material asociado a una materia, cátedra y tema, para aportar conocimiento que otros puedan encontrar y reutilizar.
   - HU17-CA1: Solo usuarios autenticados pueden compartir material.
   - HU17-CA2: Materia y tema son obligatorios; la cátedra es opcional. Tema y cátedra (si se informa) deben pertenecer a la materia.
   - HU17-CA3: Debe clasificarse como apunte, ejercicio resuelto, resumen u otro; la clasificación es obligatoria.
   - HU17-CA4: Título y descripción obligatorios con las mismas reglas de validación que HU14-CA4. Si el material incluye archivos, se validan tipos permitidos, tamaño máximo y cantidad (a definir en el plan).
   - HU17-CA5: El material aparece en el contexto de su materia/tema (y cátedra si la tiene), distinguible de las consultas y filtrable por clasificación.
   - HU17-CA6: Otros estudiantes autenticados pueden valorar su utilidad una sola vez por material, pudiendo retirar la valoración. Se muestra el total de valoraciones.
   - HU17-CA7: El material aparece como contenido relacionado en el detalle de una consulta que comparte materia y tema, priorizando la misma cátedra, con un máximo de ítems definido en el plan.

   ## Propuesta de modelo (punto de partida, validala contra lo existente)
   Usá el idioma y las convenciones de nombres que ya tenga la BDD. Unificá el nombre del concepto "cátedra" en todo el modelo (propuesta: professorship / professorship_id) en lugar de mezclar catedra y professorships.
   - professorships(id, subject_id, name, professor) + professorship_id opcional en course_sections (course_sections es por período; la cátedra debe ser estable). Si el código actual ya resuelve cátedras de otra forma, proponé la alternativa más consistente.
   - topics(id, subject_id, name, position), UNIQUE(subject_id, name).
   - posts(id, author_id, type QUESTION|MATERIAL, subject_id, professorship_id NULL, topic_id, title, body, material_kind NULL, created_at, updated_at) con CHECKs: QUESTION exige professorship_id; MATERIAL exige material_kind; título/cuerpo no vacíos. topic y professorship deben pertenecer a la misma subject.
   - post_attachments(id, post_id, file_url, file_name, mime_type).
   - comments(id, post_id, author_id, body, created_at), CHECK de no vacío.
   - material_ratings(post_id, user_id, created_at), PK(post_id, user_id).
   - notifications(id, user_id, type, actor_id, post_id, comment_id, read_at, created_at), creada en la misma transacción que el comentario y solo si el comentador != autor del post.
   - Contenido relacionado: por query (misma subject + topic, priorizando misma cátedra), sin tabla.
   - Nombre/avatar del autor: join con personal_data.
   - Índices: posts(subject_id, professorship_id, topic_id, created_at DESC), comments(post_id, created_at), notifications(user_id, read_at, created_at DESC).

   ## Qué quiero que hagas ahora
   1. Analizá el proyecto completo: migraciones Flyway existentes, entidades/modelos, capa de API/servicios, y el frontend (en especial la pantalla de Foros, sus componentes, estado, llamadas a la API, tipos y convenciones de estilo). Identificá también dónde vive hoy la documentación de BDD y de APIs (diagramas ER, diccionario de datos, OpenAPI/Swagger, README, docs/) y en qué formato está.
   2. Detectá qué ya existe y qué falta, y dónde mi propuesta de modelo choca con el código actual (por ejemplo, cómo se determina hoy "Tus cursos" y qué pasa con usuarios que no completaron el onboarding). Si algo no cierra, proponé ajustes justificados.
   3. Verificá que BDD, backend y frontend queden alineados: nombres de campos, tipos, enums, reglas de validación y límites idénticos en los tres lados, y que lo que hoy muestra la pantalla de Foros (cátedras, profesores, "tus cursos") salga de la nueva estructura sin romper lo existente (incluyendo migración de datos existentes si hace falta).
   4. Creá el archivo `docs/adr/PLAN_foro.md` con:
      - Resumen del análisis y supuestos (solo lo que verificaste en el código; lo que no puedas verificar va a preguntas abiertas, no lo asumas).
      - Decisiones de diseño y justificación.
      - Decisiones pendientes con tu recomendación, como mínimo: largos máximos de título/descripción/comentario, política de adjuntos (tipos, tamaño, almacenamiento), paginación y orden de listados, borrado de posts con comentarios (cascada vs soft delete), si se puede valorar el propio material, comportamiento de la notificación al borrar un comentario, y si hay moderación.
      - Tasks ordenadas y con dependencias, como slices verticales por HU (BDD, backend, frontend, tests de cada una), más una base común previa (professorships, topics, posts) y una task final de documentación. Cada task con: descripción, archivos a crear/modificar, IDs de criterios de aceptación que cubre (ej. HU14-CA2), y tests que lo verifican.
      - Estrategia de tests: unitarios y de integración de backend (incluyendo 401/403/404/validaciones y atomicidad comentario+notificación), constraints de BDD, y tests del frontend para formularios, estados vacíos y errores.
      - Task final obligatoria "Actualizar documentación": actualizar la documentación de la BDD (diagrama ER, diccionario de datos con tablas, columnas, constraints e índices nuevos, versión de migración Flyway) y la documentación de APIs (endpoints nuevos, request/response, códigos de error, autenticación, ejemplos), en los formatos y lugares existentes. Si no hay documentación formal, proponé dónde y cómo crearla.
      - Definition of Done por task: criterios cubiertos, tests pasando, linters y build OK, sin romper la pantalla Foros actual, documentación actualizada.
      - Riesgos y preguntas abiertas.
   5. Frená ahí. No escribas código de implementación, no crees migraciones ni modifiques archivos del proyecto salvo docs/adr/PLAN_foro.md. Esperá mi confirmación (o mis cambios al plan) antes de empezar. Al implementar, trabajá task por task, y al terminar cada una indicá qué criterios quedaron cubiertos.