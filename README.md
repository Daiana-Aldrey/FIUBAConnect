# FIUBAConnect

Red social para la facultad, híbrida entre **Reddit** (comunidades, feed,
votación, comentarios anidados) y **Stack Overflow** (preguntas técnicas,
respuestas jerárquicas, aceptación, reputación y unanswered). El diferencial
es una **capa de profesionalismo**: los posts se clasifican por tipo y las
respuestas se califican para que el contenido divulgado sea confiable.

## Stack

| Capa | Tecnología |
| --- | --- |
| Base de datos | PostgreSQL 17 (Docker) |
| Almacenamiento de objetos | MinIO (`chainguard/minio:latest`, Docker) |
| Backend | Java 21 + Spring Boot 4.1 + Gradle 9 |
| Persistencia | Spring Data JPA + Hibernate + Flyway |
| Seguridad | Spring Security + OAuth2 (Google / GSuite) |
| API | REST + OpenAPI (springdoc) |
| Frontend | React + Vite + TypeScript (pendiente) |

## Estructura del repositorio

```text
FIUBAConnect/
├── backend/             Spring Boot (Gradle)
├── frontend/            React + Vite — reservado, aún vacío
├── docs/                Decisiones de arquitectura y contexto
├── docker-compose.yml   PostgreSQL y MinIO
├── Makefile             Atajos de tareas frecuentes
└── .env.example         Plantilla de variables de entorno
```

## Requisitos

- Docker + Docker Compose.
- JDK 21 (el wrapper de Gradle lo descarga solo vía *toolchain*)
- Node.js 20+

Las imágenes de PostgreSQL y MinIO se descargan automáticamente mediante Docker Compose. MinIO utiliza la imagen `chainguard/minio:latest`.

## Puesta en marcha

### 1. Configuración del entorno

Desde la raíz del repositorio:

```bash
make env
```

Este comando crea el archivo `.env` a partir de `.env.example` si todavía no existe.

Completar las credenciales y variables necesarias antes de continuar.

### 2. Levantar la infraestructura

```bash
docker compose pull
make up
```

Se levantan los siguientes servicios:

- PostgreSQL 17.
- MinIO para almacenamiento de objetos compatible con S3.

Docker Compose descarga automáticamente las imágenes necesarias. No es necesario instalar PostgreSQL ni MinIO manualmente.

### 3. Iniciar el backend

```bash
make boot
```

El backend queda disponible en:

http://localhost:8080/api

### 4. Iniciar el frontend

En una segunda terminal:

```bash
cd frontend
npm install # solo la primera vez o al cambiar dependencias
npm run dev
```

El frontend queda disponible en:

http://localhost:5173

### 5. Uso

Abrir http://localhost:5173.

El login con Google se inicia desde el frontend y, al terminar, vuelve a él. Ambas terminales deben permanecer ejecutándose.

## Servicios disponibles

| Servicio | Dirección |
| --- | --- |
| Frontend | http://localhost:5173 |
| Backend | http://localhost:8080/api |
| PostgreSQL | localhost:5432 |
| MinIO API (S3) | http://localhost:9000 |
| MinIO Console | http://localhost:9001 |

### Verificaciones

- Health: http://localhost:8080/api/actuator/health
- Swagger: http://localhost:8080/api/swagger-ui.html
- MinIO Console: http://localhost:9001

## MinIO

MinIO se utiliza como servicio de almacenamiento de objetos, compatible con la API de Amazon S3.

### Imagen Docker

Se utiliza la imagen:

```text
chainguard/minio:latest
```

### Acceso

- **API S3:** http://localhost:9000
- **Consola web:** http://localhost:9001

Para ingresar a la consola se utilizan las credenciales definidas en las variables de entorno.

### Persistencia

Los objetos se almacenan en el volumen Docker `minio-data`.

Los datos permanecen disponibles aunque el contenedor se detenga o se recree, siempre que no se elimine el volumen.

## Comandos disponibles

Desde la raíz del repositorio:

| Comando | Descripción |
| --- | --- |
| `make help` | Lista los comandos disponibles |
| `make env` | Crea el archivo `.env` a partir de `.env.example` |
| `make up` | Levanta los servicios de infraestructura |
| `make boot` | Inicia el backend |
| `make build` | Compila y empaqueta el backend |
| `make test` | Ejecuta los tests |
| `make psql` | Abre una consola SQL contra PostgreSQL |
| `make reset` | Borra el volumen de datos configurado y recrea la base |

Para detener los servicios de infraestructura:

```bash
docker compose down
```

Para detenerlos y eliminar también los volúmenes persistentes:

```bash
docker compose down -v
```

**Atención:** el segundo comando elimina los datos persistidos de PostgreSQL y MinIO.

## Autenticación

El login es exclusivamente OAuth2 con Google (OpenID Connect) y **solo admite correos del dominio institucional `fi.uba.ar`**. No hay registro con contraseña.

### Configuración en Google Cloud

La aplicación se creó en **Google Auth Platform**, dentro de un proyecto de Google Cloud propio.

Configuración utilizada:

- **Application type:** `Web application`.
- **Authorized redirect URI:**

```text
http://localhost:8080/api/login/oauth2/code/google
```

El `/api` va incluido porque el backend corre con:

```yaml
server.servlet.context-path: /api
```

El `{baseUrl}` de Spring Security incluye el context path, por lo que la URI de redirección real es esa y no:

```text
http://localhost:8080/login/oauth2/code/google
```

### Limitaciones actuales

No se pudo crear la aplicación dentro de la organización de la UBA (FIUBA), ya que no contamos con permisos de administrador sobre esa organización de Google Workspace.

Como alternativa, se creó en un proyecto personal, con la aplicación declarada como `External` y el propio correo institucional agregado como `test user`.

Esto implica que:

- Los usuarios que no estén incluidos en la lista de `test users` no pueden iniciar sesión.
- La pantalla de consentimiento muestra el nombre y el correo del proyecto personal.
- Antes de producción hay que solicitar a alguien con permisos sobre la organización que migre la aplicación o publique la aplicación en `In production` y configure el dominio `fi.uba.ar` como autorizado, según las políticas de Google Workspace.

El campo **Authorized domains** de la pantalla de consentimiento no restringe quién puede iniciar sesión: es metadata de los dominios asociados al proyecto.

La restricción real de acceso la aplica el backend.

### Cómo funciona la autenticación

```text
1. El usuario entra a /api/auth/me.
2. Spring redirige a accounts.google.com.
3. Google autentica y vuelve a /api/login/oauth2/code/google?code=...
4. El backend canjea el código por tokens y valida el id_token.
5. GSuiteEmailFilter aplica los filtros de dominio.
6. Se crea la sesión y el usuario es redirigido a /api/auth/me.
```

### Componentes del backend

| Componente | Responsabilidad |
| --- | --- |
| `SecurityConfig` | Define la cadena de filtros y activa `oauth2Login`. |
| `GSuiteEmailFilter` | Extiende `OidcUserService` y aplica el filtro de dominio. |
| `AuthProperties` | Tipifica las propiedades `app.auth.*`, como `allowed-email-domain` y `require-verified-email`. |

Spring maneja automáticamente:

- PKCE (`code_challenge` + `S256`).
- El parámetro `state` para protección contra CSRF.
- El `nonce` para protección contra replay.

Estos mecanismos no se implementan manualmente.

### Filtro de dominio

`GSuiteEmailFilter` se ejecuta durante cada login y aplica tres validaciones, en este orden:

1. **Existencia del email:** si Google no devuelve el correo, por ejemplo, porque el usuario no autorizó el scope correspondiente, el login se aborta.
2. **Email verificado:** se comprueba que `email_verified == true`. Este dato se obtiene del `id_token` firmado por Google.
3. **Dominio institucional:** se compara el dominio del correo con `app.auth.allowed-email-domain`, cuyo valor es `fi.uba.ar`.

Si alguna validación falla, se lanza una `OAuth2AuthenticationException` y el usuario vuelve a `/login?error`.

Google garantiza la identidad de la cuenta y la verificación del correo, pero no restringe por sí solo el acceso al dominio de la facultad. Esa comprobación es responsabilidad del backend.

### Identificador de Google (`sub`)

El `id_token` de Google incluye un claim llamado `sub`, que aparece como `googleId` en la respuesta de la API.

Ejemplo:

```json
{
  "googleId": "113340634811915512034"
}
```

Características:

- Es un identificador opaco y estable que Google asigna a cada usuario.
- No cambia para esa persona aunque cambie su correo electrónico.
- Es único dentro de la aplicación, no globalmente.
- La misma persona puede tener un `sub` distinto en otra aplicación que utilice otro `client_id`.

Por estas razones, `googleId` es la clave adecuada para vincular la identidad de Google con el usuario local, en lugar de utilizar el email.

Es el atributo configurado como `userNameAttributeName` en `application.yml`.

### Endpoint de autenticación

`GET /api/auth/me`

Requiere una sesión autenticada. Si no existe una sesión, Spring Security responde con una redirección (`302`) hacia el login de Google.

Ejemplo de respuesta:

```json
{
  "googleId": "113340634811915512034",
  "email": "g****@fi.uba.ar",
  "emailVerified": true,
  "name": "G. A. O.",
  "picture": "https://lh3.googleusercontent.com/a/ACg8ocLY...=s96-c",
  "authorities": ["ROLE_USER"]
}
```

Los valores se obtienen del `OidcUser` almacenado en la sesión, no de la base de datos.

En esta etapa, el usuario todavía no se persiste localmente. `authorities` es una lista de autoridades de Spring Security; posteriormente se integrará con los roles almacenados en la tabla de usuarios.

Si el repositorio se hace público, conviene mantener enmascarados los identificadores y las URLs personales de las imágenes de perfil en los ejemplos.

## Documentación

- [`docs/architecture.md`](docs/architecture.md) — modelo de dominio y arquitectura.
- [`docs/auth-google-workspace.md`](docs/auth-google-workspace.md) — documentación y decisiones sobre autenticación.
- [`docs/adr/`](docs/adr/) — registros de decisiones de arquitectura.