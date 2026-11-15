-- V25__schema_cleanup_and_knowledge_graph.sql
-- Cierre de la Fase P1 (limpieza de esquema) y base de la Fase P2 (grafo de recomendación).
--
-- Va después de V23/V24 (biblioteca personal): el backfill usa library_items.

-- ---------------------------------------------------------------------------
-- 1. content_ratings: CHECK en lugar de la FK a rateable_content_types (borrada en V20)
-- ---------------------------------------------------------------------------
ALTER TABLE content_ratings DROP CONSTRAINT IF EXISTS content_ratings_content_type_check;
ALTER TABLE content_ratings ADD CONSTRAINT content_ratings_content_type_check
    CHECK (content_type IN ('POST_QUESTION', 'POST_MATERIAL', 'COMMENT', 'SECTION_REVIEW'));

-- ---------------------------------------------------------------------------
-- 2. followed_subjects.subject_code debe tener el mismo largo que forum_subjects.code
-- ---------------------------------------------------------------------------
ALTER TABLE followed_subjects ALTER COLUMN subject_code TYPE VARCHAR(20);

-- ---------------------------------------------------------------------------
-- 3. Interacciones usuario → publicación (aristas del grafo)
--    Una fila por (usuario, publicación, tipo); count acumula repeticiones (ej. visitas).
-- ---------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS user_post_interactions (
    user_id          BIGINT      NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    post_id          BIGINT      NOT NULL REFERENCES posts(id) ON DELETE CASCADE,
    interaction_type VARCHAR(12) NOT NULL CHECK (interaction_type IN ('AUTHORED', 'VIEWED', 'COMMENTED', 'LIKED', 'DISLIKED', 'SAVED')),
    count            INTEGER     NOT NULL DEFAULT 1 CHECK (count >= 1),
    first_at         TIMESTAMPTZ NOT NULL DEFAULT now(),
    last_at          TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (user_id, post_id, interaction_type)
);

CREATE INDEX IF NOT EXISTS idx_user_post_interactions_post ON user_post_interactions (post_id);
CREATE INDEX IF NOT EXISTS idx_user_post_interactions_user_last ON user_post_interactions (user_id, last_at DESC);

-- ---------------------------------------------------------------------------
-- 4. Afinidad usuario → tag (aristas ponderadas del grafo de conocimiento)
-- ---------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS user_tag_affinity (
    user_id    BIGINT           NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    tag_id     BIGINT           NOT NULL REFERENCES tags(id) ON DELETE CASCADE,
    weight     DOUBLE PRECISION NOT NULL DEFAULT 0 CHECK (weight >= 0),
    updated_at TIMESTAMPTZ      NOT NULL DEFAULT now(),
    PRIMARY KEY (user_id, tag_id)
);

CREATE INDEX IF NOT EXISTS idx_user_tag_affinity_tag ON user_tag_affinity (tag_id);

-- ---------------------------------------------------------------------------
-- 5. Backfill: autoría, comentarios y votos ya existentes alimentan el grafo desde el día uno
-- ---------------------------------------------------------------------------
INSERT INTO user_post_interactions (user_id, post_id, interaction_type, first_at, last_at)
SELECT author_id, id, 'AUTHORED', created_at, created_at FROM posts
ON CONFLICT DO NOTHING;

INSERT INTO user_post_interactions (user_id, post_id, interaction_type, count, first_at, last_at)
SELECT author_id, post_id, 'COMMENTED', COUNT(*), MIN(created_at), MAX(created_at)
FROM comments GROUP BY author_id, post_id
ON CONFLICT DO NOTHING;

INSERT INTO user_post_interactions (user_id, post_id, interaction_type, first_at, last_at)
SELECT user_id, content_id, CASE WHEN vote_type = 'LIKE' THEN 'LIKED' ELSE 'DISLIKED' END, created_at, created_at
FROM content_ratings
WHERE content_type IN ('POST_QUESTION', 'POST_MATERIAL')
  AND EXISTS (SELECT 1 FROM posts p WHERE p.id = content_id)
ON CONFLICT DO NOTHING;

-- Publicaciones guardadas en la biblioteca personal (V23/V24)
INSERT INTO user_post_interactions (user_id, post_id, interaction_type, first_at, last_at)
SELECT owner_id, source_post_id, 'SAVED', created_at, created_at
FROM library_items
WHERE origin = 'COMMUNITY' AND source_post_id IS NOT NULL
ON CONFLICT DO NOTHING;

-- Mismos pesos que ForumInteractionService: AUTHORED 4, SAVED 3.5, LIKED 3, COMMENTED 2.
INSERT INTO user_tag_affinity (user_id, tag_id, weight)
SELECT upi.user_id, pt.tag_id,
       SUM(CASE upi.interaction_type WHEN 'AUTHORED' THEN 4 WHEN 'SAVED' THEN 3.5 WHEN 'COMMENTED' THEN 2 WHEN 'LIKED' THEN 3 ELSE 0 END)
FROM user_post_interactions upi
JOIN post_tags pt ON pt.post_id = upi.post_id
WHERE upi.interaction_type IN ('AUTHORED', 'SAVED', 'COMMENTED', 'LIKED')
GROUP BY upi.user_id, pt.tag_id
ON CONFLICT DO NOTHING;
