# T0 — Resultados de verificación previa

## Backend
- Migraciones Flyway:
  - `V1__init_schema.sql` (schema consolidado)
  - `V2__init_data.sql` (seed inicial)
  - Migraciones consolidadas en **V1** (esquema, incluyendo Foros) y **V2**
    (datos iniciales).
- Convenciones confirmadas: `snake_case`, `BIGSERIAL`, `TIMESTAMPTZ DEFAULT now()`, `ON DELETE CASCADE`, índices explícitos en FKs.
- `ddl-auto: validate`, Flyway único responsable del esquema.
- Tests con Testcontainers PostgreSQL 17-alpine, `@SpringBootTest`, `@ActiveProfiles("test")` (ej. `OnboardingPreferencesIntegrationTest`, `AcademicStatusIntegrationTest`).
- Auth: Google OAuth2, cookie HttpOnly, CSRF `CookieCsrfTokenRepository.withHttpOnlyFalse()`, token en cookie `XSRF-TOKEN`, header requerido `X-XSRF-TOKEN`. Filtrado por `CsrfCookieFilter`.
- Errores de validación: `400 Bad Request` con cuerpo `{errors:[{field,message}]}` (ver `ProfileExceptionHandler`). No se encontró uso de `422`.
- Paginación: no se detectaron usos de `Pageable`/`page/size` en el código explorado. Convención a verificar.
- Guarda de onboarding: campo `users.onboarding_completed BOOLEAN NOT NULL DEFAULT FALSE`. Frontend usa `RequireSession` con `onboarding: 'pending'|'completed'` y backend expone `/api/auth/me` con el flag.
- BDD actual: `docs/bdd.md` refleja el esquema consolidado, incluyendo Foros.
  `academic_subject_courses.state ∈ (IN_PROGRESS, COMPLETED)` confirmado.
- `personal_data.first_name VARCHAR(30)`, `last_name VARCHAR(30)` opcionales; `avatar_url OPTIONAL`.

## Frontend
- Stack: React 18 + Vite, React Router 6, sin librería UI externa.
- `AppSidebar` contiene ítem **Foros** deshabilitado ("Próximamente") y `to` ausente.
- No existe ruta `/foros`, ni componentes ni llamadas a `/api/forums`.
- Cliente HTTP usa `fetch` con `credentials: 'include'` y header `X-XSRF-TOKEN` leído de cookie.
- Guardas: `RequireSession` redirige según `user.onboardingCompleted`. `RequirePersonalData` verifica presencia de perfil.
- Tokens/componentes: estilos en `src/styles/*.css` (`global.css`, `app-layout.css`, etc.). Componentes base: `AppSidebar`, `RequireSession`, formularios, estados vacíos, toasts.
- Modo oscuro: no se detectó soporte explícito en código explorado.

## Ajustes al plan
- El esquema de Foros quedó integrado en `V1__init_schema.sql`.
- Código de error de validación: usar **400** (actual del repo), no 422, manteniendo formato `{errors:[{field,message}]}`.
- Paginación: confirmar convención real antes de implementar endpoints. Asumir `page` base 0 si no hay evidencia.
- UI: especificación minimalista a validar con usuario antes de T1.

## Especificación UI minimalista (validar)
- Reutilizar tokens y componentes existentes; sin librerías nuevas.
- `/foros`: búsqueda cliente, secciones "Tus cursos"/"Otros foros", tarjetas de cátedra.
- `/foros/c/:id`: listado con filtros tema/tipo/clasificación, botones "Nueva consulta"/"Compartir material", estados vacío/cargando/error.
- `/foros/m/:code`: vista de materia.
- `/foros/p/:id`: detalle con autor, fecha, links, comentarios, valoración y relacionados.
- `/foros/notificaciones`: bandeja simple, badge en sidebar.
- Formularios apilados, errores por campo, `maxLength` iguales a backend.
