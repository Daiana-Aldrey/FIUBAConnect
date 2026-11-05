# Deuda técnica

## CSRF en el frontend de Foros

**Estado:** resuelto en las mutaciones actuales de Foros; queda como deuda de
arquitectura hasta centralizar el cliente HTTP.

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

Mientras no exista ese cliente, toda nueva mutación debe tomar el token de
`XSRF-TOKEN` y enviarlo como `X-XSRF-TOKEN`.
