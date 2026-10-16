# ADR 0001 — Layout de monorepo

- **Estado:** Aceptado
- **Fecha:** 2026-10-15

## Contexto

El proyecto tiene un backend Spring Boot (Java, Gradle) y un frontend React
(TypeScript, npm). Ambos se despliegan juntos y comparten un contrato de API
muy cercano. Hay que decidir si viven en repositorios separados o en uno.

## Decisión

Monorepo con directorios hermanos en la raíz:

```
backend/    Spring Boot + Gradle
frontend/   React + Vite + npm
docs/       documentación y ADRs
```

Gradle **no** orchestra el frontend: son dos sistemas de build independientes,
lo cual evita que un fallo de npm rompa el build de Java (y viceversa).

## Consecuencias

**A favor**
- Un solo `clone`, un solo PR, un solo issue tracker.
- Los cambios de contrato (DTOs) se pueden revisar en un mismo diff.
- `docker-compose.yml` y `.env` compartidos en la raíz.

**En contra**
- Un `git clone` descarga dos stacks de tooling.
- Hay que ser explícito con los `.gitignore` por proyecto.

## Alternativas consideradas

- **Repos separados:** mejor aislamiento y despliegue independiente, pero
  duplica la configuración y el versionado del contrato de API.
- **Todo en un build Gradle:** descartado. Acopla el frontend a Gradle sin
  ganar nada, porque Vite ya tiene su propio pipeline.
