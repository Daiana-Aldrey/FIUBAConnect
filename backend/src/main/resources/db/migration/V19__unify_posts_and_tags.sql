-- V19__unify_posts_and_tags.sql
-- Unifica publicaciones (consultas y materiales) en un solo tipo de contenido.
-- Permite tags múltiples por publicación y archivos adjuntos opcionales.
--
-- Las columnas type y material_kind se mantienen físicamente en la tabla por
-- compatibilidad con la entidad JPA (Post.java), pero dejan de tener restricciones
-- CHECK y de NOT NULL. El negocio ya no las usa para clasificar; la clasificación
-- pasa a hacerse exclusivamente por tags (tabla tags / post_tags).

-- 1. Tabla de tags globales (crece orgánicamente cuando los usuarios publican)
-- Estilo Instagram / StackOverflow: cualquier alumno puede sumar tags arbitrarios.
CREATE TABLE IF NOT EXISTS tags (
    id           BIGSERIAL    PRIMARY KEY,
    slug         VARCHAR(60)  NOT NULL UNIQUE,   -- Normalizado: minúsculas, sin tildes, alfanumérico + guiones
    display_name VARCHAR(60)  NOT NULL,          -- Ej: 'Álgebra Lineal', 'Valgrind', 'Parcial 1'
    usage_count  INTEGER      NOT NULL DEFAULT 0 CHECK (usage_count >= 0),
    created_at   TIMESTAMPTZ  NOT NULL DEFAULT now()
);

CREATE INDEX IF NOT EXISTS idx_tags_slug ON tags (slug text_pattern_ops);
CREATE INDEX IF NOT EXISTS idx_tags_usage_count ON tags (usage_count DESC);

-- 2. Relación N:M entre publicaciones y tags (1 a 8 tags por publicación)
CREATE TABLE IF NOT EXISTS post_tags (
    post_id    BIGINT      NOT NULL REFERENCES posts(id) ON DELETE CASCADE,
    tag_id     BIGINT      NOT NULL REFERENCES tags(id) ON DELETE CASCADE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (post_id, tag_id)
);

CREATE INDEX IF NOT EXISTS idx_post_tags_tag ON post_tags (tag_id, post_id);

-- 3. Hacer topic_id y professorship_id formalmente opcionales para cualquier publicación
-- (ya lo eran en parte según el tipo; ahora lo son para todas)
ALTER TABLE posts ALTER COLUMN topic_id DROP NOT NULL;
ALTER TABLE posts ALTER COLUMN professorship_id DROP NOT NULL;

-- 4. Hacer type y material_kind opcionales (ya no definen el tipo de publicación)
ALTER TABLE posts ALTER COLUMN type DROP NOT NULL;
ALTER TABLE posts ALTER COLUMN material_kind DROP NOT NULL;

-- 5. Eliminar restricciones CHECK que obligaban a type y material_kind
ALTER TABLE posts DROP CONSTRAINT IF EXISTS posts_type_check;
ALTER TABLE posts DROP CONSTRAINT IF EXISTS posts_material_kind_check;

-- 5. Eliminar CHECKs cruzados entre type y material_kind (nombres autogenerados por PostgreSQL)
DO $$
DECLARE
    rec RECORD;
BEGIN
    FOR rec IN (
        SELECT conname FROM pg_constraint
        WHERE conrelid = 'posts'::regclass
          AND contype = 'c'
          AND pg_get_constraintdef(oid) ILIKE ANY (ARRAY[
              '%type <> %',
              '%material_kind IN %'
          ])
    ) LOOP
        EXECUTE 'ALTER TABLE posts DROP CONSTRAINT ' || rec.conname;
    END LOOP;
END $$;

-- 6. Índice de búsqueda full-text simple sobre título y cuerpo
CREATE INDEX IF NOT EXISTS idx_posts_search ON posts USING GIN (
    to_tsvector('spanish', coalesce(title, '') || ' ' || coalesce(body, ''))
);
