-- V16: Tabla unificada de valoraciones (LIKE/DISLIKE) para contenido polimórfico

-- 1. Tabla de tipos de contenido valorables (configurable)
CREATE TABLE IF NOT EXISTS rateable_content_types (
    content_type    VARCHAR(30) PRIMARY KEY,
    description     VARCHAR(100) NOT NULL,
    enabled         BOOLEAN NOT NULL DEFAULT TRUE
);

INSERT INTO rateable_content_types (content_type, description, enabled) VALUES
    ('POST_QUESTION', 'Consultas en foros', TRUE),
    ('POST_MATERIAL', 'Materiales de estudio en foros', TRUE),
    ('COMMENT', 'Comentarios en posts de foros', TRUE),
    ('SECTION_REVIEW', 'Reseñas de comisiones', TRUE)
ON CONFLICT (content_type) DO NOTHING;

-- 2. Tabla unificada de valoraciones
CREATE TABLE IF NOT EXISTS content_ratings (
    id              BIGSERIAL PRIMARY KEY,
    content_type    VARCHAR(30) NOT NULL REFERENCES rateable_content_types(content_type),
    content_id      BIGINT NOT NULL,
    user_id         BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    vote_type       VARCHAR(10) NOT NULL CHECK (vote_type IN ('LIKE', 'DISLIKE')),
    created_at      TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT content_ratings_unique_active UNIQUE (content_type, content_id, user_id)
);

-- Índices para consultas de agregados y listados
CREATE INDEX IF NOT EXISTS idx_content_ratings_content ON content_ratings (content_type, content_id);
CREATE INDEX IF NOT EXISTS idx_content_ratings_user ON content_ratings (user_id, created_at DESC);
CREATE INDEX IF NOT EXISTS idx_content_ratings_aggregate
    ON content_ratings (content_type, content_id, vote_type)
    WHERE vote_type IN ('LIKE', 'DISLIKE');

-- 3. Migrar datos de material_ratings (posts tipo MATERIAL)
INSERT INTO content_ratings (content_type, content_id, user_id, vote_type, created_at)
SELECT 'POST_MATERIAL', mr.post_id, mr.user_id, mr.vote_type, mr.created_at
FROM material_ratings mr
JOIN posts p ON p.id = mr.post_id
WHERE p.type = 'MATERIAL'
ON CONFLICT (content_type, content_id, user_id) DO NOTHING;

-- 4. Migrar datos de material_ratings (posts tipo QUESTION - si existieran votos)
INSERT INTO content_ratings (content_type, content_id, user_id, vote_type, created_at)
SELECT 'POST_QUESTION', mr.post_id, mr.user_id, mr.vote_type, mr.created_at
FROM material_ratings mr
JOIN posts p ON p.id = mr.post_id
WHERE p.type = 'QUESTION'
ON CONFLICT (content_type, content_id, user_id) DO NOTHING;

-- 5. Migrar datos de comment_ratings
INSERT INTO content_ratings (content_type, content_id, user_id, vote_type, created_at)
SELECT 'COMMENT', cr.comment_id, cr.user_id, cr.vote_type, cr.created_at
FROM comment_ratings cr
ON CONFLICT (content_type, content_id, user_id) DO NOTHING;

-- Nota: SECTION_REVIEW se encuentra habilitado en rateable_content_types para permitir valoraciones
-- comunitarias de las reseñas de comisiones. No se migran registros de section_reviews como votos
-- dado que representan reseñas creadas por su autor (y no votos de otros usuarios), evitando
-- votos propios del autor y conversiones arbitrarias de puntajes neutrales.
