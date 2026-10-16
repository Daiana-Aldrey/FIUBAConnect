# Arquitectura

## Objetivo del producto

Plataforma de la facultad: un espacio donde los estudiantes publican,
responden y consultan contenido de la carrera, con foco en que la información
que circula sea confiable y verificable.

Este documento describe la **base técnica**. El modelo de dominio todavía no
está definido: las decisiones de producto se documentarán acá o en ADRs
conforme se tomen.

## Estructura del backend

Paquete base: `ar.edu.uba.fiuba.connect`

Organización **por feature** (no por capa técnica), para que cada módulo
crezca sin acoplamiento. Los paquetes se crean a medida que se agreguen
funcionalidades:

| Paquete | Responsabilidad |
| --- | --- |
| `config` | Configuración transversal, OpenAPI, properties |
| `config/properties` | Records `@ConfigurationProperties` tipados |
| `config/security` | `SecurityFilterChain`, reglas de acceso |
| `auth` | Login OAuth2, validación de dominio, mapeo de identidad |
| `auth/oauth2` | `GSuiteEmailFilter` |
| `auth/api` | Controllers del módulo |

Existe además el paquete raíz `user`, reservado y todavía vacío.

Nombres tentativos para módulos futuros: `notification`, `search`, `media`.

## Capas dentro de un feature

```
<feature>/
├── api/           # controllers + DTOs de entrada/salida
├── domain/        # entidades, value objects, reglas
├── application/   # casos de uso (services)
└── infrastructure/# repositories JPA + mappers
```

## Persistencia

- **Flyway** es la única fuente de verdad del esquema. `ddl-auto: validate`.
- Migraciones en `backend/src/main/resources/db/migration`, llamadas
  `V<timestamp>__descripcion.sql`.
- Nombres de tabla en `snake_case`; entidades en `PascalCase`.
- IDs `BIGSERIAL`; se evalúa `UUID` si en el futuro hay sharding.
- Timestamps en `TIMESTAMPTZ`, siempre UTC.

## Configuración

- `application.yml` — base, con placeholders de variables de entorno.
- `application-dev.yml` — logging verboso, restart de devtools.
- `application-prod.yml` — pool grande, logging restringido, graceful shutdown.
- Propiedades propias bajo el prefijo `app.*`.

## Variables de entorno

Definidas en `.env` (gitignored). Plantilla en `.env.example`. Ningún secreto
se versiona; las credenciales de Google se inyectan por entorno.

El `Makefile` hace `include .env` + `export`, sin eso `make boot` arranca sin
`GOOGLE_CLIENT_ID` y Spring falla al validar la registration.

## Qué falta decidir

- Modelo de dominio y conjuntos de datos.
- Contrato de la API REST (versionado, paginación, errores, idempotencia).
- ¿JWT propio para el frontend o sesiones con cookie `HttpOnly`?
- ¿Redis para cache/rate limiting o Postgres primero?
- ¿Elasticsearch/OpenSearch o Postgres full-text al principio?
- Notificaciones: ¿push, email, o solo in-app al principio?
