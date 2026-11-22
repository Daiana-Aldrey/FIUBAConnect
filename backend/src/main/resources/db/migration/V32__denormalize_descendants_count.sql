-- ============================================================================
-- V32__denormalize_descendants_count.sql
-- Guarda en cada post/comentario la cantidad total de descendientes para no
-- tener que recorrer el subárbol en cada lectura del foro.
-- El mantenimiento (+1 al responder, -n al borrar) lo hace ForumPostService.
-- ============================================================================

ALTER TABLE posts ADD COLUMN IF NOT EXISTS descendants_count INTEGER NOT NULL DEFAULT 0;

-- Backfill: se generan todos los pares (ancestro, descendiente) del grafo de
-- respuestas y se cuenta cuántos descendientes tiene cada nodo.
WITH RECURSIVE edges AS (
    SELECT id, parent_id FROM posts WHERE parent_id IS NOT NULL
), walk AS (
    SELECT parent_id AS ancestor, id AS descendant
    FROM edges
    UNION ALL
    SELECT w.ancestor, e.id
    FROM walk w
    JOIN edges e ON e.parent_id = w.descendant
)
UPDATE posts p
SET descendants_count = counts.n
FROM (
    SELECT ancestor, COUNT(*) AS n
    FROM walk
    GROUP BY ancestor
) counts
WHERE p.id = counts.ancestor;
