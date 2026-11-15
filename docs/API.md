# FIUBAConnect API

Documentación funcional de la API REST del backend.

## Acceso

### URL base

En desarrollo:

```text
http://localhost:8080/api
```

### Swagger UI y OpenAPI

- Swagger UI: <http://localhost:8080/api/swagger-ui.html>
- Especificación OpenAPI: <http://localhost:8080/api/api-docs>

### Autenticación

Los endpoints protegidos requieren una sesión iniciada mediante Google OAuth2.
El flujo de autenticación comienza en:

```text
GET /api/oauth2/authorization/google
```

La sesión se mantiene mediante una cookie `HttpOnly`. Las rutas de Swagger y
health check son públicas; las rutas de negocio requieren autenticación.

## Resumen de endpoints

| Método | Ruta | Autenticación | Descripción |
| --- | --- | --- | --- |
| `GET` | `/auth/me` | Sí | Obtener la identidad autenticada |
| `GET` | `/users/me` | Sí | Obtener el perfil propio |
| `PUT` | `/users/me` | Sí | Actualizar el perfil propio |
| `GET` | `/users/me/career` | Sí | Obtener la carrera propia |
| `GET` | `/users/me/s_nets` | Sí | Obtener las redes sociales propias |
| `GET` | `/careers` | Sí | Listar carreras disponibles |
| `GET` | `/careers/{code}/department` | Sí | Obtener el departamento de una carrera |
| `GET` | `/departments/{code}` | Sí | Obtener un departamento por código |
| `GET` | `/academic-events` | Sí | Listar eventos del calendario académico |
| `GET` | `/academic-events/opportunities` | Sí | Buscar charlas, talleres y actividades activas |
| `POST` | `/academic-events` | Sí | Crear un evento académico puntual |
| `GET` | `/agenda` | Sí | Obtener la agenda personal |
| `POST` | `/agenda` | Sí | Agregar un evento académico o crear uno personal |
| `PATCH` | `/agenda/{id}` | Sí | Editar un evento personal propio |
| `DELETE` | `/agenda/{id}` | Sí | Eliminar un evento propio de la agenda |
| `GET` | `/forums/subjects` | Sí | Listar materias canónicas del foro |
| `GET` | `/forums/subjects/{code}/professorships` | Sí | Listar cátedras de una materia |
| `GET` | `/forums/subjects/{code}/topics` | Sí | Listar temas de una materia |
| `GET` | `/forums/professorships` | Sí | Listar foros con separación Tus cursos / Otros |
| `GET` | `/forums/posts` | Sí | Listar publicaciones con filtros |
| `GET` | `/forums/posts/{id}` | Sí | Obtener detalle de publicación |
| `GET` | `/forums/posts/{id}/comments` | Sí | Listar comentarios de una publicación |
| `POST` | `/forums/posts/questions` | Sí | Crear consulta |
| `POST` | `/forums/posts/materials` | Sí | Crear material |
| `PUT` | `/forums/posts/{id}/rating` | Sí | Valorar material como útil |
| `DELETE` | `/forums/posts/{id}/rating` | Sí | Retirar valoración |
| `GET` | `/forums/posts/{id}/related` | Sí | Obtener materiales relacionados |
| `POST` | `/forums/posts/{id}/comments` | Sí | Crear comentario |
| `DELETE` | `/forums/posts/{id}/comments/{commentId}` | Sí | Eliminar propio comentario |
| `GET` | `/forums/notifications` | Sí | Listar notificaciones |
| `GET` | `/forums/notifications/unread-count` | Sí | Contar notificaciones no leídas |
| `PATCH` | `/forums/notifications/{id}` | Sí | Marcar notificación como leída |
| `GET` | `/conversations` | Sí | Listar conversaciones activas del usuario |
| `POST` | `/conversations` | Sí | Crear o recuperar conversación 1 a 1 |
| `GET` | `/conversations/{id}` | Sí | Obtener detalle y estado de una conversación |
| `GET` | `/conversations/{id}/messages` | Sí | Listar mensajes ordenados cronológicamente |
| `POST` | `/conversations/{id}/messages` | Sí | Enviar un mensaje dentro de una conversación |
| `PUT` | `/conversations/{id}/read` | Sí | Marcar mensajes no leídos como leídos |
| `GET` | `/connections/search` | Sí | Buscar estudiantes por nombre (o sugerir por afinidad si no hay coincidencias) |

Las rutas se muestran sin el prefijo `/api`; debe agregarse al utilizarlas.

## Autenticación

### Obtener la identidad autenticada

```http
GET /api/auth/me
```

Devuelve los datos de identidad obtenidos desde Google y las autoridades de la
sesión actual.

#### Respuesta `200 OK`

```json
{
  "googleId": "113340634811915512034",
  "email": "alumno@fi.uba.ar",
  "emailVerified": true,
  "name": "Ada Lovelace",
  "picture": "https://lh3.googleusercontent.com/...",
  "authorities": [
    "ROLE_USER"
  ]
}
```

#### Respuesta `302 Found`

Se produce cuando no existe una sesión autenticada. Spring Security redirige al
inicio del login de Google; no devuelve el mismo JSON de la respuesta `200`.

## Perfil de usuario

La identidad del usuario se obtiene de la sesión. El cliente no envía un `userId` y no puede consultar o modificar el perfil de otra persona.

### Obtener mi perfil

```http
GET /api/users/me
```

#### Respuesta `200 OK`

```json
{
  "institutionalEmail": "alumno@fi.uba.ar",
  "padron": "123456",
  "firstName": "Ada",
  "lastName": "Lovelace",
  "career": {
    "code": "036",
    "name": "Ingeniería en Informática"
  },
  "phone": "+5491112345678",
  "bio": "Estudiante de informática"
}
```

`institutionalEmail` y `padron` son campos de solo lectura. El padrón puede ser
`null` si todavía no fue informado por la fuente institucional.

#### Respuestas

- `200 OK`: perfil obtenido.
- `302 Found`: usuario no autenticado; redirección al login de Google.
- `404 Not Found`: no existe información personal asociada al usuario.

### Actualizar mi perfil

```http
PUT /api/users/me
Content-Type: application/json
```

#### Cuerpo de la solicitud

```json
{
  "firstName": "Ada",
  "lastName": "Lovelace",
  "careerCode": "036",
  "phone": "+5491112345678",
  "bio": "Estudiante de informática"
}
```

Campos:

| Campo | Tipo | Obligatorio | Restricciones |
| --- | --- | --- | --- |
| `firstName` | `string` | Sí | Entre 3 y 30 caracteres |
| `lastName` | `string` | Sí | Entre 3 y 30 caracteres |
| `careerCode` | `string` | Sí | Debe existir en el catálogo de carreras |
| `phone` | `string` | No | Máximo 18 caracteres |
| `bio` | `string` | No | Máximo 300 caracteres |

El correo institucional no forma parte del cuerpo actualizable.
Los cambios inválidos se rechazan completamente y no se persiste ninguna parte
de la solicitud.

#### Respuesta `200 OK`

```json
{
  "message": "Datos personales guardados correctamente",
  "profile": {
    "institutionalEmail": "alumno@fi.uba.ar",
    "padron": null,
    "firstName": "Ada",
    "lastName": "Lovelace",
    "career": {
      "code": "036",
      "name": "Ingeniería en Informática"
    },
    "phone": "+5491112345678",
    "bio": "Estudiante de informática"
  }
}
```

#### Respuesta `400 Bad Request`

Los errores de validación se devuelven por campo:

```json
{
  "errors": [
    {
      "field": "firstName",
      "message": "El nombre debe tener entre 3 y 30 caracteres"
    },
    {
      "field": "careerCode",
      "message": "La carrera seleccionada no está disponible"
    }
  ]
}
```

#### Otras respuestas

- `200 OK`: perfil actualizado.
- `400 Bad Request`: datos inválidos o carrera inexistente.
- `302 Found`: usuario no autenticado; redirección al login de Google.

### Obtener mi carrera

```http
GET /api/users/me/career
```

#### Respuesta `200 OK`

```json
{
  "code": "036",
  "name": "Ingeniería en Informática"
}
```

#### Respuestas

- `200 OK`: carrera obtenida.
- `302 Found`: usuario no autenticado; redirección al login de Google.
- `404 Not Found`: el usuario no tiene una carrera configurada.

### Obtener mis redes sociales

```http
GET /api/users/me/s_nets
```

#### Respuesta `200 OK`

```json
[
  {
    "name": "GitHub",
    "link": "https://github.com/usuario"
  },
  {
    "name": "LinkedIn",
    "link": "https://linkedin.com/in/usuario"
  }
]
```

Si el perfil no tiene redes asociadas, devuelve una lista vacía:

```json
[]
```

## Carreras

### Listar carreras disponibles

```http
GET /api/careers
```

#### Respuesta `200 OK`

```json
[
  {
    "code": "018",
    "name": "Licenciatura en Análisis de Sistemas"
  },
  {
    "code": "036",
    "name": "Ingeniería en Informática"
  }
]
```

El resultado completo contiene las carreras cargadas en el catálogo
institucional.

### Obtener el departamento de una carrera

```http
GET /api/careers/{code}/department
```

Ejemplo:

```http
GET /api/careers/036/department
```

#### Respuesta `200 OK`

```json
{
  "code": "75",
  "name": "Departamento de Computación (Software e Informática)"
}
```

#### Respuestas

- `200 OK`: departamento obtenido.
- `302 Found`: usuario no autenticado; redirección al login de Google.
- `404 Not Found`: carrera inexistente o sin departamento asociado.

## Departamentos

### Obtener un departamento

```http
GET /api/departments/{code}
```

Ejemplo:

```http
GET /api/departments/75
```

#### Respuesta `200 OK`

```json
{
  "code": "75",
  "name": "Departamento de Computación (Software e Informática)"
}
```

#### Respuestas

- `200 OK`: departamento obtenido.
- `302 Found`: usuario no autenticado; redirección al login de Google.
- `404 Not Found`: departamento inexistente.

## Calendario académico

### Listar eventos académicos

```http
GET /api/academic-events?year=2026&month=3&category=INSCRIPCIONES
```

Todos los parámetros son opcionales. `year` y `month` filtran por eventos que
se superponen con el período solicitado; un evento que atraviesa meses aparece
en cada mes correspondiente. `category` filtra por categoría.

#### Respuesta `200 OK`

```json
[
  {
    "id": 1,
    "title": "Inscripción para Cursar Asignaturas",
    "description": "Período de inscripción a materias a través de SIU Guaraní.",
    "startDate": "2026-03-02",
    "endDate": "2026-03-07",
    "category": "INSCRIPCIONES",
    "color": "#7863b5",
    "academicEventId": 1,
    "location": "Online"
  }
]
```

`location` es obligatorio en los eventos académicos. Los períodos que se
gestionan por web (inscripciones, trámites) tienen `"Online"`. En la agenda
personal, los eventos personales devuelven `location: null`.

El calendario oficial 2026-2027 se carga idempotentemente desde
`backend/src/seeds/academic_events_2026.json`.

### Buscar eventos y oportunidades

```http
GET /api/academic-events/opportunities?q=inteligencia%20artificial&category=CHARLAS
```

Devuelve las charlas, talleres y actividades (`CHARLAS`, `TALLERES`,
`ACTIVIDADES`) que todavía no terminaron (`endDate >= hoy`), en orden
cronológico: fecha de inicio, luego hora (los de todo el día primero) y título.

- `q` (opcional): palabras clave. Cada palabra tiene que aparecer en el título,
  la descripción o el lugar; no distingue mayúsculas ni acentos.
- `category` (opcional): `CHARLAS`, `TALLERES` o `ACTIVIDADES`.

Respuestas:

- `200 OK`: lista con el mismo formato que `GET /api/academic-events`; vacía si
  nada coincide.
- `400 Bad Request`: `category` fuera de las tres permitidas.

### Crear un evento académico

```http
POST /api/academic-events
Content-Type: application/json
X-XSRF-TOKEN: <token>
```

```json
{
  "title": "Charla de orientación",
  "description": "Actividad académica puntual",
  "startDate": "2026-04-10",
  "endDate": "2026-04-10",
  "category": "CHARLAS",
  "location": "Aula Magna, Paseo Colón 850"
}
```

Devuelve `201 Created`. Por ahora no existe una interfaz ni un rol de
moderación específico para este endpoint.

## Agenda personal

### Obtener mi agenda

```http
GET /api/agenda
```

Devuelve los eventos del usuario autenticado. `academicEventId` es no nulo para
eventos académicos guardados y nulo para eventos personales.

### Agregar un evento a mi agenda

Para guardar un evento académico:

```http
POST /api/agenda
Content-Type: application/json
X-XSRF-TOKEN: <token>

{"academicEventId": 1}
```

Para crear un evento personal:

```json
{
  "title": "Entrega del trabajo práctico",
  "startDate": "2026-04-15",
  "endDate": "2026-04-15",
  "category": "ENTREGA"
}
```

`title`, `startDate` y `category` son obligatorios. Si no se envía `endDate`,
se utiliza el mismo valor de `startDate`, por lo que el evento dura un día.
Cuando se envían ambas fechas, `startDate` no puede ser posterior a `endDate`,
por lo que también pueden ser la misma fecha.
`description` y
`color` son opcionales; si no se envía un color, se utiliza `#000000`. El
identificador se asigna automáticamente y no debe enviarse con un valor en la
solicitud (`academicEventId` puede omitirse o enviarse como `null`).
Devuelve `201 Created` con título, descripción, rango, categoría, color,
identificador y origen. No se permite guardar dos veces el mismo evento
académico para un usuario; esa operación devuelve `400` con un error por
campo.

### Eliminar un evento de mi agenda

```http
DELETE /api/agenda/{id}
X-XSRF-TOKEN: <token>
```

Devuelve `204 No Content`. Solo puede eliminarse un registro perteneciente al
usuario autenticado; los identificadores ajenos responden `404`.

### Editar un evento personal

```http
PATCH /api/agenda/{id}
Content-Type: application/json
X-XSRF-TOKEN: <token>
```

Recibe los mismos campos de un evento personal y devuelve el evento actualizado.
Solo pueden editarse eventos personales pertenecientes al usuario autenticado.

Las mutaciones requieren sesión autenticada y token CSRF. Las validaciones usan
el formato de errores por campo documentado en esta API.

## Health check

El health check está disponible sin autenticación:

```http
GET /api/actuator/health
```

### Respuesta `200 OK`

```json
{
  "status": "UP",
  "groups": [
    "liveness",
    "readiness"
  ]
}
```

## Foros Académicos

Los endpoints de foros requieren sesión autenticada y onboarding completo. Las mutaciones requieren `X-XSRF-TOKEN`. Errores comunes: `401 Unauthorized`, `403 Forbidden` sin onboarding, `404 Not Found` recurso inexistente, `400 Bad Request`/`422 Unprocessable Entity` por validación.

### Catálogos y foros

```http
GET /api/forums/subjects
```
Respuesta `200 OK`: `[{code, name}]`

```http
GET /api/forums/subjects/{code}/professorships
```
Respuesta `200 OK`: `[{id, name, professors:[...]}]` Errores: 401, 403, 404

```http
GET /api/forums/subjects/{code}/topics
```
Respuesta `200 OK`: `[{id, name}]` ordenados por position. Errores: 401, 403, 404

```http
GET /api/forums/professorships
```
Respuesta `200 OK`: `{mine:[], others:[]}` con `ForumDto {id, name, subject:{code,name}, professors:[...], posts_count}`. Errores: 401, 403

```http
GET /api/forums/subject-forums
```
Respuesta `200 OK`: `{mine:[], others:[]}`. Cada materia incluye `code`, `name`, `category`, `professorships`, `posts_count` y `academic_state`.
`mine` contiene materias en `IN_PROGRESS` (Cursando), `COMPLETED` (Final pendiente) o `RETAKEN` (Recursada); el historial de recursada no destaca una materia ya aprobada.
Si códigos equivalentes tienen estados distintos, la etiqueta prioriza Cursando, Final pendiente y Recursada, en ese orden. En `others`, `academic_state` es `null`.

### Publicaciones

```http
GET /api/forums/posts?subject_code=&professorship_id?=&topic_id?=&type?=&material_kind?=&sort?=&page=&size=
```
Respuesta `200 OK`: página de `PostSummaryDto`. Errores: 401, 403, 404, 400

```http
GET /api/forums/posts/{id}
```
Respuesta `200 OK`: `PostDetailDto`. Errores: 401, 403, 404

```http
POST /api/forums/posts/questions
Content-Type: application/json
```
Cuerpo:
```json
{
  "subject_code": "ALGO1",
  "professorship_id": 1,
  "topic_id": 3,
  "title": "Duda sobre recursión",
  "body": "¿Cómo se resuelve este ejercicio?"
}
```
`professorship_id` y `topic_id` son obligatorios para una consulta.
Respuesta `201 Created`. Errores: 401, 403, 404, 400.

```http
POST /api/forums/posts/materials
Content-Type: application/json
```
Cuerpo:
```json
{
  "subject_code": "ALGO1",
  "professorship_id": 1,
  "topic_id": 3,
  "title": "Resumen de la unidad 1",
  "body": "Material de repaso",
  "material_kind": "RESUMEN",
  "links": ["https://ejemplo.com/material"]
}
```
`professorship_id` es opcional; `topic_id`, `material_kind` y al menos un link
son obligatorios. Los códigos válidos de `material_kind` son:
`APUNTE`, `RESUMEN`, `EJERCICIO_RESUELTO`, `EXAMEN_RESUELTO` y `OTRO`.
`EXAMEN_RESUELTO` unifica parciales y finales resueltos.
Respuesta `201 Created`. Errores: 401, 403, 404, 400.

No existe un `POST /api/forums/posts` genérico. El frontend debe elegir
`/posts/questions` o `/posts/materials` según el tipo de publicación.

### Búsqueda, orden y vigencia del contenido (HU12)

```http
GET /api/forums/search?q=recursion&sort=RELEVANCE&page=0&size=20
```
Respuesta `200 OK`: página de consultas, respuestas y materiales. Filtros opcionales: `subject_code`, `professorship_id`, `topic_id` y `type` (`QUESTION`, `ANSWER`, `MATERIAL`).
Las respuestas incluyen `post_id` para navegar a su consulta. En la interfaz, el filtro Respuestas está disponible al buscar texto.

`sort` acepta `RELEVANCE`, `NEWEST` y `RATING`; un valor inválido devuelve `400`.
En `/posts` el valor por defecto es `NEWEST`; en `/search`, `RELEVANCE`.
`NEWEST` ordena por fecha e ID descendentes. `RATING` usa likes menos dislikes, luego fecha e ID descendentes.
En búsquedas, Relevancia prioriza las materias recomendadas y las coincidencias de texto, con desempate por valoración neta, fecha e ID. Sin texto, en `/posts`, Relevancia equivale a Mejor valorados.
El orden se aplica antes de paginar.

```http
PATCH /api/forums/posts/{id}/outdated
Content-Type: application/json
```
Cuerpo: `{"outdated": true}` para marcar o `{"outdated": false}` para quitar la marca.
Solo el autor, con sesión y onboarding completo, puede modificarla. Requiere `X-XSRF-TOKEN`.
Respuesta `204 No Content`; `400` si falta el booleano, `403` para un usuario distinto del autor o con onboarding incompleto, `404` si la publicación no existe y `401` sin sesión.

Los resúmenes, detalles y resultados de búsqueda de publicaciones incluyen `outdated`; el detalle agrega `can_mark_outdated`.
Las respuestas no heredan la marca de su consulta. La marca es manual y mantiene visible el contenido.
La fecha de creación se obtiene del campo existente `created_at`.

### Comentarios

```http
GET /api/forums/posts/{id}/comments
```
Respuesta `200 OK`: `[CommentDto]`. Errores: 401, 403, 404

```http
POST /api/forums/posts/{id}/comments
```
Cuerpo: `{body}`. Respuesta `201 Created`. Errores: 401, 403, 404, 400

```http
DELETE /api/forums/posts/{id}/comments/{commentId}
```
Respuesta `204 No Content`. Errores: 401, 403, 404

### Valoración y relacionados

```http
PUT /api/forums/posts/{id}/rating
```
Respuesta `200 OK`: `{rated_by_me:true, total}`. Errores: 401, 403, 404, 400

```http
DELETE /api/forums/posts/{id}/rating
```
Respuesta `200 OK`: `{rated_by_me:false, total}`. Errores: 401, 404

Ambas mutaciones requieren el header `X-XSRF-TOKEN` con el valor de la cookie
`XSRF-TOKEN`.

```http
GET /api/forums/posts/{id}/related
```
Respuesta `200 OK`: `[PostSummaryDto]` máx 3. Errores: 401, 403, 404

### Notificaciones

```http
GET /api/forums/notifications
```
Respuesta `200 OK`: página de notificaciones. Errores: 401, 403

```http
GET /api/forums/notifications/unread-count
```
Respuesta `200 OK`: `{count}`. Errores: 401, 403

```http
PATCH /api/forums/notifications/{id}
```
Respuesta `200 OK`. Errores: 401, 403, 404

## Conexiones

### Buscar estudiantes

```http
GET /api/connections/search?q=lucia%20martinez&career=036&page=0
```

Busca estudiantes por nombre y apellido para enviarles una solicitud de
conexión. Cada palabra de `q` tiene que aparecer en el nombre completo; no
distingue mayúsculas ni acentos. Primero aparecen quienes tienen un nombre o
apellido que empieza con la búsqueda; después, el resto en orden alfabético
por apellido. Los resultados se paginan de a 10.

No incluye al propio usuario, cuentas no activas, usuarios que no terminaron
el onboarding ni usuarios con un bloqueo en cualquier dirección. Sí incluye a
los ya conectados y a quienes tienen una solicitud pendiente, indicando el
estado. No expone email, padrón ni teléfono.

**Sin coincidencias:** si la búsqueda no coincide con nadie, la respuesta trae
`mode: "SUGGESTED"` y, en lugar de coincidencias, perfiles sugeridos ordenados
por afinidad con el usuario (los mismos pesos que los matches sugeridos:
materias en común, intereses en común, misma sede y mismo turno, más un punto
por misma carrera). Las sugerencias excluyen a conexiones existentes y
solicitudes pendientes, respetan el filtro `career` y también se paginan de a
10. Cada sugerencia incluye `matchReason`.

- `q` (obligatorio): al menos 2 caracteres.
- `career` (opcional): código de carrera.
- `page` (opcional, desde 0, por defecto 0).

#### Respuesta `200 OK`

```json
{
  "results": [
    {
      "userId": 12,
      "name": "Lucía Martínez",
      "careerCode": "036",
      "careerName": "Ingeniería en Informática",
      "campus": "PASEO_COLON",
      "shift": "NOCHE",
      "avatarUrl": null,
      "connectionStatus": "NONE",
      "requestId": null,
      "matchReason": null
    }
  ],
  "page": 0,
  "pageSize": 10,
  "total": 1,
  "totalPages": 1,
  "mode": "SEARCH"
}
```

`connectionStatus` puede ser `NONE`, `PENDING_SENT`, `PENDING_RECEIVED`,
`CONNECTED` o `COOLDOWN`. `requestId` indica la solicitud pendiente cuando el
estado es `PENDING_SENT` o `PENDING_RECEIVED`, para cancelarla, aceptarla o
rechazarla con los endpoints de `/api/connections/requests`.

Errores: `400` (búsqueda de menos de 2 caracteres o página negativa), `401`, `403`.

## Convenciones de errores

Las validaciones del perfil utilizan el siguiente formato:

```json
{
  "errors": [
    {
      "field": "nombreDelCampo",
      "message": "Descripción del error"
    }
  ]
}
```

Las redirecciones `302` son gestionadas por Spring Security. Las respuestas `404`
indican que el recurso solicitado no existe o que el usuario todavía no tiene
la información asociada.
