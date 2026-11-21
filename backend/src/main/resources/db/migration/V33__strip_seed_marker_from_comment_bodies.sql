-- ============================================================================
-- V33__strip_seed_marker_from_comment_bodies.sql
-- V31 usó un prefijo visible como marcador de idempotencia. Ya no hace falta
-- que el usuario lo vea: se quita del cuerpo de los comentarios sembrados.
-- ============================================================================

UPDATE posts
SET body = regexp_replace(body, '^\[hilo-anidado-v31\] ', '')
WHERE body LIKE '[hilo-anidado-v31]%';
