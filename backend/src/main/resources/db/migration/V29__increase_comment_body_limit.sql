-- ============================================================================
-- V29__increase_comment_body_limit.sql
-- Unifica el límite máximo de caracteres de comentarios con el de publicaciones (4000).
-- ============================================================================

DO $$
DECLARE
    rec RECORD;
BEGIN
    FOR rec IN (
        SELECT conname FROM pg_constraint
        WHERE conrelid = 'comments'::regclass
          AND contype = 'c'
          AND pg_get_constraintdef(oid) ILIKE '%char_length(body)%'
    ) LOOP
        EXECUTE 'ALTER TABLE comments DROP CONSTRAINT ' || quote_ident(rec.conname);
    END LOOP;
END $$;

ALTER TABLE comments
    ADD CONSTRAINT chk_comments_body_length CHECK (btrim(body) <> '' AND char_length(body) <= 4000);
