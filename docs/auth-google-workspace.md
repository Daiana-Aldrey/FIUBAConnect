# Autenticación con Google OAuth2 (GSuite institucional)

## Objetivo

Permitir el registro/login **exclusivamente** a personas con una casilla de
correo del dominio institucional de la facultad, y que ese correo esté
**verificado** por Google. No hay registro con contraseña.

## Decisión base

**Spring Security OAuth2 Client** con el registro `google` ya declarado en
`application.yml`. Google actúa como proveedor OpenID Connect, así que el
`id_token` viene firmado y validado: no hace falta llamar a la API de Google
para comprobar el correo.

Scopes pedidos: `openid`, `profile`, `email`.

> Con solo `email` alcanza para validar dominio. El scope `profile` está por
> conveniencia (nombre y foto), no es necesario para la validación.

## Dos etapas de validación

### Etapa 1 — Restricción por dominio (barato, en cada login)

Después del callback, un `OAuth2UserService` propio intercepta la autenticación:

1. Leer `email` del `OidcUser`.
2. Verificar `email_verified == true`.
3. Verificar que el dominio del correo sea igual a
   `app.auth.allowed-email-domain` (por ejemplo `fiuba.uba.ar`).
4. Si falla cualquiera, lanzar `OAuth2AuthenticationException` → 403.

Esto cubre el caso "alguien con Gmail puede usar un alias de GSuite que no
pertenece a la facultad". Google ya garantiza que el correo sea del dominio
G Suite, pero **no** que esa cuenta esté incluida en la organización de la
facultad si el dominio es compartido o hay altas pendientes.

### Etapa 2 — Restricción por grupo (opcional, si la facultad lo pide)

Si el grupo de Google Admin es la fuente de verdad de "es alumno/docente de
esta facultad":

-Pedir el scope `https://www.googleapis.com/auth/admin.directory.group.readonly`.
- Al autenticar, llamar a la Directory API y verificar la pertenencia.
- Requiere configurar la **delegated domain-wide authority** en la consola de
  Google Admin con el client ID como actor autorizado.

Es más preciso pero implica dependencia de un servicio de Google con permisos
altos. Conviene tratarlo como feature toggle (`app.auth.use-group-membership`),
activable solo si el acuerdo con la facultad lo exige.

## Modelo local

Google es la fuente de identidad, pero el usuario **se persiste localmente** para
guardar estado propio (rol, datos académicos, preferencias):

| Columna | Origen |
| --- | --- |
| `email` | claim `email` de Google |
| `email_verified` | claim `email_verified` |
| `provider` | `google` |
| `provider_user_id` | claim `sub` del `id_token` |
| `authorities` / `roles` | local (STUDENT, TEACHER, ASSISTANT, MODERATOR, ADMIN) |

El `sub` de Google es estable y único por par (proveedor, subject): es la clave
de vinculación correcta, **no** el correo.

## Sesión hacia el frontend

Dos alternativas, a definir:

1. **Sesión con cookie** — el backend mantiene la sesión, cookie `HttpOnly`.
   Más simple y seguro por defecto; requiere CORS con credenciales y dominio
   compartido o proxy.
2. **JWT propio** — el backend emite un token de acceso tras el login OAuth2.
   Más agnóstico al cliente, útil si habrá app móvil. Costo: configuración de
   `resource server`, rotación de secretos y revocación.

Pendiente de decisión. Registrala como ADR en [`docs/adr/`](adr/) cuando elijas.

## Configuración en Google Cloud

1. Crear un proyecto en <https://console.cloud.google.com>.
2. Habilitar **Google+ API** ya no es necesario; alcanza con el servicio de
   identidad de Google (OAuth 2.0 + OpenID Connect).
3. Crear un **OAuth Client ID** de tipo *Web application*.
4. Authorized redirect URIs: `http://localhost:8080/login/oauth2/code/google`
   (y el equivalente de producción).
5. Copiar client ID y secret a `.env`.

## Checklist de seguridad

- [ ] `email_verified` obligatorio; nunca confiar solo en el claim de correo.
- [ ] Comparación de dominio en `equalsIgnoreCase` y sin depender de subdominios
      no autorizados.
- [ ] Secretos solo por variable de entorno, nunca en el repo ni en el frontend.
- [ ] `.env` gitignored (ya está en `.gitignore`).
- [ ] `redirect-uri` sin comodines; el backend es el único que valida el state.
- [ ] Rate limiting sobre `/login/oauth2/**`.
