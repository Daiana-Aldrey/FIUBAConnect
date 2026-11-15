-- V23__personal_library.sql
-- Biblioteca personal (HU 27): espacio privado de cada usuario para guardar notas,
-- enlaces, imágenes, documentos y referencias a publicaciones del foro.
--
-- * Todo es privado: el backend siempre filtra por owner_id.
-- * La clasificación es fija: materia (forum_subjects) + MaterialKind del foro.
-- * Los elementos de tipo POST guardan solo una referencia (source_post_id), nunca
--   una copia. Quitar uno de la biblioteca no toca la publicación original, y si el
--   autor la borra, el elemento queda con source_title y source_post_id en NULL.
-- * Los archivos propios se guardan en MinIO bajo library/{owner_id}/ y solo se
--   sirven a través de /library/items/{id}/file (validando al dueño).

CREATE TABLE library_items (
    id             BIGSERIAL    PRIMARY KEY,
    owner_id       BIGINT       NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    kind           VARCHAR(20)  NOT NULL CHECK (kind IN ('NOTE', 'LINK', 'IMAGE', 'DOCUMENT', 'POST')),
    title          VARCHAR(200) NOT NULL,
    body           VARCHAR(4000),
    url            VARCHAR(500),
    file_path      VARCHAR(500),
    file_name      VARCHAR(255),
    mime_type      VARCHAR(100),
    size_bytes     BIGINT,
    subject_code   VARCHAR(20)  REFERENCES forum_subjects(code) ON DELETE SET NULL,
    material_kind  VARCHAR(20)  CHECK (material_kind IN ('APUNTE', 'EJERCICIO_RESUELTO', 'RESUMEN', 'OTRO')),
    source_post_id BIGINT       REFERENCES posts(id) ON DELETE SET NULL,
    source_title   VARCHAR(200),
    created_at     TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at     TIMESTAMPTZ  NOT NULL DEFAULT now(),

    -- No se puede guardar dos veces la misma publicación (los NULL no chocan entre sí)
    CONSTRAINT library_items_owner_post_unique UNIQUE (owner_id, source_post_id)
);

CREATE INDEX idx_library_items_owner_created ON library_items (owner_id, created_at DESC);
