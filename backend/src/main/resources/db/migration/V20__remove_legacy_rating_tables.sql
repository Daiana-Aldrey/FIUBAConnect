-- V20__remove_legacy_rating_tables.sql
-- Elimina las tablas de valoración obsoletas tras la unificación en content_ratings (V18).
-- material_ratings, comment_ratings y rateable_content_types ya no son usadas por ninguna consulta.

-- Quitar la FK de content_ratings a rateable_content_types para poder borrar
-- esta última sin arrastrar a content_ratings.
ALTER TABLE content_ratings DROP CONSTRAINT IF EXISTS content_ratings_content_type_fkey;

DROP TABLE IF EXISTS material_ratings CASCADE;
DROP TABLE IF EXISTS comment_ratings CASCADE;
DROP TABLE IF EXISTS rateable_content_types CASCADE;
