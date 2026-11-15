# Deuda técnica

## CSRF en el frontend de Foros

**Estado:** cliente HTTP compartido creado en `frontend/src/api/http.ts` (Sprint 5).
Ya lo usan Foros (listados, detalle, formulario, votos, feed), Agenda, Conexiones,
Planificador e Inicio. Quedan pendientes: migrar el resto de las pantallas que
todavía llaman a `fetch` directo y agregar pruebas automatizadas (el frontend
aún no tiene runner de tests).

Spring Security protege las operaciones que modifican datos con un token CSRF.
El backend expone el token en la cookie `XSRF-TOKEN` y espera que el frontend lo
envíe en el header `X-XSRF-TOKEN`. Las peticiones de lectura (`GET`) no necesitan
ese header, pero sí deben mantener `credentials: 'include'`.

La deuda pendiente es que cada componente todavía implementa la lectura de la
cookie y la construcción de headers por separado. Esto puede provocar que una
nueva mutación omita el token y termine en `403 Forbidden`.

### Criterio de resolución definitivo

Crear un cliente HTTP compartido para `/api` que:

1. incluya credenciales por defecto;
2. agregue `X-XSRF-TOKEN` automáticamente en `POST`, `PUT`, `PATCH` y `DELETE`;
3. traduzca respuestas `401`, `403`, `404` y errores de validación a un formato
   común;
4. evite duplicar `document.cookie` en componentes y páginas;
5. tenga pruebas para una lectura y para cada tipo de mutación.

Toda mutación nueva debe usar `http.post/put/patch/delete` de `api/http.ts`, que
agrega `credentials: 'include'` y `X-XSRF-TOKEN` automáticamente y traduce los
errores (401/403/404/validación) a `HttpError`.
