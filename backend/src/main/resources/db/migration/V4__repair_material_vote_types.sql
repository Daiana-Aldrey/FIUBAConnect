ALTER TABLE material_ratings
    ADD COLUMN IF NOT EXISTS vote_type VARCHAR(10) NOT NULL DEFAULT 'LIKE';

DO $$
BEGIN
    IF NOT EXISTS (
        SELECT 1
        FROM pg_constraint
        WHERE conname = 'material_ratings_vote_type_check'
    ) THEN
        ALTER TABLE material_ratings
            ADD CONSTRAINT material_ratings_vote_type_check
            CHECK (vote_type IN ('LIKE', 'DISLIKE'));
    END IF;
END $$;
