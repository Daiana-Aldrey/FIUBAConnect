ALTER TABLE material_ratings
    ADD COLUMN vote_type VARCHAR(10) NOT NULL DEFAULT 'LIKE';

ALTER TABLE material_ratings
    ADD CONSTRAINT material_ratings_vote_type_check
    CHECK (vote_type IN ('LIKE', 'DISLIKE'));
