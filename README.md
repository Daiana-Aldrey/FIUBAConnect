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
| Backend | Java 21 + Spring Boot 4.1 + Gradle 9 |
| Persistencia | Spring Data JPA + Hibernate + Flyway |
| Seguridad | Spring Security + OAuth2 (Google / GSuite) |
| API | REST + OpenAPI (springdoc) |
| Frontend | React + Vite + TypeScript (pendiente) |

## Estructura del repositorio

```
FIUBAConnect/
├── backend/          Spring Boot (Gradle)
├── frontend/         React + Vite — reservado, aún vacío
├── docs/             Decisiones de arquitectura y contexto
├── docker-compose.yml PostgreSQL para desarrollo
├── Makefile          Atajos de tareas frecuentes
└── .env.example     Plantilla de variables de entorno
```

## Requisitos

- JDK 21 (el wrapper de Gradle lo descarga solo vía *toolchain*)
- Docker + Docker Compose
- Node.js 20+ (cuando exista el frontend)


## Puesta en marcha

### Terminal 1 — Backend
```bash
make env     # solo la primera vez; completar credenciales en .env
make up      # PostgreSQL
make boot    # backend en http://localhost:8080/api
```

### Terminal 2 — Frontend
```bash
cd frontend
npm install  # solo la primera vez o al cambiar dependencias
npm run dev  # frontend en http://localhost:5173
```

### Uso
Abrir **http://localhost:5173**. El login con Google se inicia desde el frontend
y, al terminar, vuelve a él. Ambas terminales deben quedar corriendo.

Verificaciones:

- Health: <http://localhost:8080/api/actuator/health>
- Swagger: <http://localhost:8080/api/swagger-ui.html>


## Comandos

```bash
make help      # lista todos los comandos
make build     # compila y empaqueta
make test      # corre los tests
make psql      # shell SQL contra el contenedor
make reset     # borra el volumen y recrea la base
```

## Autenticación

El login es exclusivamente OAuth2 con Google (OpenID Connect) y **solo admite
correos del dominio institucional `fi.uba.ar`**. No hay registro con contraseña.

### Configuración en Google Cloud

La aplicación se creó en **Google Auth Platform** dentro de un proyecto de
Google Cloud propio:

- **Application type**: `Web application`
- **Authorized redirect URI**: `http://localhost:8080/api/login/oauth2/code/google`

> El `/api` va incluido porque el backend corre con
> `server.servlet.context-path: /api`. El `{baseUrl}` de Spring Security
> incluye el context path, así que la URI de redirección real es esa y no
> `http://localhost:8080/login/oauth2/code/google`.

**No se pudo crear la aplicación dentro de la organización de la UBA (FIUBA)**: no tenemos permisos de administrador sobre esa organización
de Google Workspace. La alternativa fue crearla en un proyecto personal, con la
aplicación declarada como **External** y el propio correo institucional
agregado como *test user*.

Consecuencias que quedan pendientes:

- Los usuarios fuera de la lista de *test users* no pueden entrar.
- El consent screen muestra el nombre/email del proyecto personal.
- Antes de producción hay que pedir a alguien con permisos sobre la
  organización que migre la aplicación, o al menos publicarla en `In production`
  y agregar el dominio `fi.uba.ar` como autorizado.

El campo **Authorized domains** de la pantalla de consentimiento **no** restringe
quién puede iniciar sesión: es metadata de qué dominios te pertenecen. La
restricción real la aplica el backend (ver abajo).

### Cómo funciona

```
1. El usuario entra a  /api/auth/me
2. Spring redirige a accounts.google.com
3. Google autentica y vuelve a /api/login/oauth2/code/google?code=...
4. El backend canjea el código por tokens y valida el id_token
5. GSuiteEmailFilter aplica los filtros de dominio
6. Se crea la sesión y el usuario es redirigido a /api/auth/me
```

Piezas del backend:

| Pieza | Rol |
| --- | --- |
| `SecurityConfig` | Define la cadena de filtros y activa `oauth2Login` |
| `GSuiteEmailFilter` | Extiende `OidcUserService` y aplica el filtro de dominio |
| `AuthProperties` | Tipa `app.auth.*` (`allowed-email-domain`, `require-verified-email`) |

Spring maneja por su cuenta PKCE (`code_challenge` + `S256`), el parámetro
`state` anti-CSRF y el `nonce` anti-replay. Esos tres no los implementamos
nosotros.

### El filtro de dominio

`GSuiteEmailFilter` corre en cada login y aplica tres chequeos, en orden:

1. **Existe el email.** Si Google no lo devuelve (el usuario no autorizó el
   scope, por ejemplo), el login se aborta.
2. **`email_verified == true`.** Se lee del `id_token`, que Google firma.
   Nunca se confía en un email sin verificar.
3. **El dominio es `fi.uba.ar`.** Se compara contra
   `app.auth.allowed-email-domain`. Si no coincide, se corta el login.

Si alguno falla se lanza `OAuth2AuthenticationException` y el usuario vuelve a
`/login?error`. **Google por sí solo no restringe el acceso**: garantiza que el
correo esté verificado, pero no que la cuenta pertenezca a la facultad. Esa
comprobación es código propio.

### La `googleId` (`sub`)

El `id_token` de Google incluye un claim llamado **`sub`** que aparece como
`googleId` en la respuesta de la API:

```
"googleId": "113340634811915512034"
```

Qué es y por qué es la clave correcta para vincular el usuario local:

- Es un **identificador opaco y estable** que Google asigna a cada usuario.
- **No cambia nunca** para esa persona, aunque cambie de correo. El email sí
  puede cambiar (se gradúa, cambia de cátedra); el `sub` no.
- Es **único dentro de la aplicación**, no global: la misma persona tiene un
  `sub` distinto en otra app que use otro `client_id`. Por eso no sirve como
  identificador universal, pero sí como clave foránea hacia nuestra tabla.
- Es el `userNameAttributeName` configurado en `application.yml`.

Por eso el modelo local de usuario va a colgar de `googleId` y **no** del email.

### Qué devuelve el endpoint

`GET /api/auth/me` — requiere sesión; sin ella responde `302` al login de
Google.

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

Los valores salen del `OidcUser` de la sesión, no de la base de datos: **el
usuario todavía no se persiste**. `authorities` es una lista fija de Spring
Security; más adelante pasó a salir de la tabla de usuarios.

> Si el repositorio se hace público, conviene enmascarar el `googleId` y el
> `picture` de este ejemplo.
Dos cosas que quedan desalineadas con el README actual y no toqué, decime si querés que las arregle:
1. La sección "Estado" dice "no hay código Java: src/main/java está vacío y la clase principal se crea cuando empiece el desarrollo" — ya es falso.
2. La sección "Puesta en marcha" aclara "cuando exista la clase principal". Ya existe.
## Documentación

- [`docs/architecture.md`](docs/architecture.md) — modelo de dominio
- [`docs/auth-google-workspace.md`](docs/auth-google-workspace.md) — plan de auth
- [`docs/adr/`](docs/adr/) — decisiones de arquitectura
