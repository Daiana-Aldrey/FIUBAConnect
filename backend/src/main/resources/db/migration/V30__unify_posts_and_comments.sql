-- ============================================================================
-- V30__unify_posts_and_comments.sql
-- Unifica la tabla comments dentro de posts: cada comentario pasa a ser un
-- post con type = 'COMMENT' y parent_id apuntando al post/comentario padre.
--
-- Permite profundidad ilimitada y deja preparadas las consultas por hilo:
--   * parent_id: padre directo (NULL en publicaciones raíz)
--   * root_id:   publicación raíz del hilo (NULL en publicaciones raíz)
--   * depth:     nivel dentro del hilo (0 en la raíz, 1 en respuestas directas)
--   * accepted:  respuesta aceptada por el autor del post raíz
--
-- Migra además los votos, notificaciones, reportes y actividad que apuntaban
-- a comments, para que sigan funcionando sin cambios para el usuario.
-- ============================================================================

-- ---------------------------------------------------------------------------
-- 1. Columnas del árbol de comentarios
-- ---------------------------------------------------------------------------
ALTER TABLE posts ADD COLUMN IF NOT EXISTS parent_id BIGINT;
ALTER TABLE posts ADD COLUMN IF NOT EXISTS root_id BIGINT;
ALTER TABLE posts ADD COLUMN IF NOT EXISTS depth INTEGER NOT NULL DEFAULT 0;
ALTER TABLE posts ADD COLUMN IF NOT EXISTS accepted BOOLEAN NOT NULL DEFAULT FALSE;

-- ---------------------------------------------------------------------------
-- 2. Título opcional solo para comentarios
--    Las publicaciones raíz siguen exigiendo título no vacío.
-- ---------------------------------------------------------------------------
ALTER TABLE posts ALTER COLUMN title DROP NOT NULL;

ALTER TABLE posts DROP CONSTRAINT IF EXISTS posts_title_check;
ALTER TABLE posts ADD CONSTRAINT posts_title_check
    CHECK (title IS NULL OR btrim(title) <> '');

ALTER TABLE posts DROP CONSTRAINT IF EXISTS posts_root_title_check;
ALTER TABLE posts ADD CONSTRAINT posts_root_title_check
    CHECK (COALESCE(type, '') = 'COMMENT' OR title IS NOT NULL);

ALTER TABLE posts DROP CONSTRAINT IF EXISTS posts_type_check;
ALTER TABLE posts ADD CONSTRAINT posts_type_check
    CHECK (type IS NULL OR type IN ('QUESTION', 'MATERIAL', 'COMMENT'));

-- ---------------------------------------------------------------------------
-- 3. Forma del árbol: raíz (sin padre) o comentario (con padre y raíz)
-- ---------------------------------------------------------------------------
ALTER TABLE posts DROP CONSTRAINT IF EXISTS posts_thread_shape_check;
ALTER TABLE posts ADD CONSTRAINT posts_thread_shape_check CHECK (
    (parent_id IS NULL AND root_id IS NULL AND depth = 0)
    OR (parent_id IS NOT NULL AND root_id IS NOT NULL AND depth > 0)
);

ALTER TABLE posts DROP CONSTRAINT IF EXISTS posts_parent_not_self_check;
ALTER TABLE posts ADD CONSTRAINT posts_parent_not_self_check
    CHECK (parent_id IS NULL OR parent_id <> id);

ALTER TABLE posts DROP CONSTRAINT IF EXISTS posts_root_not_self_check;
ALTER TABLE posts ADD CONSTRAINT posts_root_not_self_check
    CHECK (root_id IS NULL OR root_id <> id);

-- ---------------------------------------------------------------------------
-- 4. FKs e índices para navegar el árbol
-- ---------------------------------------------------------------------------
ALTER TABLE posts DROP CONSTRAINT IF EXISTS posts_parent_id_fkey;
ALTER TABLE posts ADD CONSTRAINT posts_parent_id_fkey
    FOREIGN KEY (parent_id) REFERENCES posts(id) ON DELETE CASCADE;

ALTER TABLE posts DROP CONSTRAINT IF EXISTS posts_root_id_fkey;
ALTER TABLE posts ADD CONSTRAINT posts_root_id_fkey
    FOREIGN KEY (root_id) REFERENCES posts(id) ON DELETE CASCADE;

CREATE INDEX IF NOT EXISTS idx_posts_parent_created ON posts(parent_id, created_at);
CREATE INDEX IF NOT EXISTS idx_posts_root_created ON posts(root_id, created_at);

-- Una sola respuesta aceptada por padre.
CREATE UNIQUE INDEX IF NOT EXISTS idx_posts_one_accepted_per_parent
    ON posts(parent_id) WHERE accepted;

-- ---------------------------------------------------------------------------
-- 5. Migrar comments a posts
-- ---------------------------------------------------------------------------
ALTER TABLE posts ADD COLUMN IF NOT EXISTS legacy_comment_id BIGINT;
CREATE UNIQUE INDEX IF NOT EXISTS idx_posts_legacy_comment
    ON posts(legacy_comment_id) WHERE legacy_comment_id IS NOT NULL;

INSERT INTO posts (
    author_id, type, subject_code, professorship_id, topic_id,
    title, body, created_at, parent_id, root_id, depth, legacy_comment_id
)
SELECT
    c.author_id,
    'COMMENT',
    p.subject_code,
    p.professorship_id,
    p.topic_id,
    NULL,
    c.body,
    c.created_at,
    p.id,
    p.id,
    1,
    c.id
FROM comments c
JOIN posts p ON p.id = c.post_id
ORDER BY c.id;

-- ---------------------------------------------------------------------------
-- 6. Reapuntar votos de comentarios al nuevo id de post
--    Se quita temporalmente la unique para evitar conflictos durante el UPDATE.
-- ---------------------------------------------------------------------------
ALTER TABLE content_ratings DROP CONSTRAINT IF EXISTS content_ratings_unique_active;

UPDATE content_ratings cr
SET content_id = p.id
FROM posts p
WHERE cr.content_type = 'COMMENT'
  AND p.legacy_comment_id = cr.content_id;

ALTER TABLE content_ratings ADD CONSTRAINT content_ratings_unique_active
    UNIQUE (content_type, content_id, user_id);

-- ---------------------------------------------------------------------------
-- 7. Reapuntar notificaciones, reportes y actividad
-- ---------------------------------------------------------------------------
ALTER TABLE notifications DROP CONSTRAINT IF EXISTS notifications_comment_id_fkey;

ALTER TABLE forum_reports DROP CONSTRAINT IF EXISTS forum_reports_comment_id_fkey;
ALTER TABLE forum_reports DROP CONSTRAINT IF EXISTS forum_reports_unique_comment;

UPDATE notifications n
SET comment_id = p.id
FROM posts p
WHERE p.legacy_comment_id = n.comment_id;

UPDATE forum_reports fr
SET comment_id = p.id
FROM posts p
WHERE p.legacy_comment_id = fr.comment_id;

UPDATE activity_log al
SET target_id = p.id
FROM posts p
WHERE al.action_type = 'COMMENT_CREATED'
  AND al.target_type = 'COMMENT'
  AND p.legacy_comment_id = al.target_id;

ALTER TABLE forum_reports ADD CONSTRAINT forum_reports_unique_comment
    UNIQUE (comment_id, reporter_id, reason);

ALTER TABLE notifications ADD CONSTRAINT notifications_comment_id_fkey
    FOREIGN KEY (comment_id) REFERENCES posts(id) ON DELETE CASCADE;

ALTER TABLE forum_reports ADD CONSTRAINT forum_reports_comment_id_fkey
    FOREIGN KEY (comment_id) REFERENCES posts(id) ON DELETE CASCADE;

-- ---------------------------------------------------------------------------
-- 8. Eliminar la tabla vieja y la columna de mapeo
-- ---------------------------------------------------------------------------
DROP TABLE comments;

ALTER TABLE posts DROP COLUMN legacy_comment_id;
