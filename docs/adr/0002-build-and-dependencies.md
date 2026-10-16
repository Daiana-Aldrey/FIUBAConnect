# ADR 0002 — Gestor de dependencias y build

- **Estado:** Aceptado
- **Fecha:** 2026-10-15

## Backend

- **Gradle** (Kotlin DSL) con **version catalog** (`gradle/libs.versions.toml`).
- Spring Boot **4.1.1**, Java toolchain **21 LTS**.
- Dependencias de Spring Boot gestionadas por el BOM (plugin
  `io.spring.dependency-management`), así que en `libs.versions.toml` esas
  librerías se declaran **sin versión**.

## Frontend

- **Vite** + **npm** + TypeScript.

## Por qué version catalog

Centraliza versiones en un solo archivo TOML versionable y con autocompletado.
Evita el `build.gradle.kts` inflado y hace explícito qué librería usa cuál
versión. Cuando el frontend exista, se puede sumar `pnpm` como workspace si
algún día aparecen paquetes compartidos.

## Notas

- `ddl-auto: validate`. El esquema lo maneja **Flyway**, nunca Hibernate.
- Testcontainers con PostgreSQL para tests de integración, para no depender de
  un Postgres local ni de H2 (que no reproduce fielmente el motor real).
