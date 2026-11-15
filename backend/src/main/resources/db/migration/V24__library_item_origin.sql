-- V24__library_item_origin.sql
-- Separa el ORIGEN de un elemento (propio o de la comunidad) de su TIPO.
--
-- * origin lo completa el backend al crear el elemento y no se puede editar:
--   OWN = creado en la biblioteca, COMMUNITY = guardado desde el foro.
--   Se guarda como columna (y no se deduce de source_post_id) porque ese campo
--   queda en NULL si el autor borra la publicación.
-- * kind deja de tener el valor POST: los elementos de la comunidad toman el tipo
--   según el contenido de la publicación (imagen > documento > enlace > nota).

ALTER TABLE library_items
    ADD COLUMN origin VARCHAR(20) NOT NULL DEFAULT 'OWN'
        CONSTRAINT library_items_origin_check CHECK (origin IN ('OWN', 'COMMUNITY'));

UPDATE library_items SET origin = 'COMMUNITY' WHERE kind = 'POST';

-- Enlace guardado desde el foro: se conserva una copia del primer link
UPDATE library_items li
SET url = (SELECT pl.url FROM post_links pl WHERE pl.post_id = li.source_post_id ORDER BY pl.id LIMIT 1)
WHERE li.kind = 'POST' AND li.url IS NULL;

UPDATE library_items li
SET kind = CASE
    WHEN EXISTS (SELECT 1 FROM post_files pf WHERE pf.post_id = li.source_post_id AND pf.mime_type LIKE 'image/%') THEN 'IMAGE'
    WHEN EXISTS (SELECT 1 FROM post_files pf WHERE pf.post_id = li.source_post_id) THEN 'DOCUMENT'
    WHEN li.url IS NOT NULL THEN 'LINK'
    ELSE 'NOTE'
END
WHERE li.kind = 'POST';

ALTER TABLE library_items DROP CONSTRAINT IF EXISTS library_items_kind_check;
ALTER TABLE library_items
    ADD CONSTRAINT library_items_kind_check CHECK (kind IN ('NOTE', 'LINK', 'IMAGE', 'DOCUMENT'));

CREATE INDEX idx_library_items_owner_origin ON library_items (owner_id, origin);
