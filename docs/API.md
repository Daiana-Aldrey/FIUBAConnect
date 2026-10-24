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
