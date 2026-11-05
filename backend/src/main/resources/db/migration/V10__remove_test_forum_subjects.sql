-- Elimina las materias de foro de prueba (TEST-*) creadas en V2: los foros ahora se generan
-- a partir de las materias reales del plan (ForumCatalogSeed).
-- Las publicaciones se borran primero porque su FK a cátedras/temas no es en cascada;
-- comentarios, votos, links y notificaciones caen en cascada con cada publicación.
DELETE FROM posts WHERE subject_code LIKE 'TEST-%';

-- Cátedras, docentes, temas y mapeos de códigos caen en cascada con la materia.
DELETE FROM forum_subjects WHERE code LIKE 'TEST-%';
