-- Historia "Consultar eventos y oportunidades":
--   * academic_events.location: lugar del evento (obligatorio). Los períodos
--     que se gestionan por SIU Guaraní / web (inscripciones, trámites,
--     publicaciones de oferta) quedan como 'Online'.
--   * Nueva categoría TALLERES junto a CHARLAS y ACTIVIDADES.

ALTER TABLE academic_events ADD COLUMN location VARCHAR(200);

UPDATE academic_events SET location = 'Online'
WHERE category IN ('INSCRIPCIONES', 'TRAMITES');

UPDATE academic_events SET location = 'Online'
WHERE category = 'CURSOS_VERANO' AND title <> 'Inicio de los Cursos de Verano';

UPDATE academic_events SET location = 'Sedes FIUBA (Paseo Colón 850 y Las Heras 2214)'
WHERE category IN ('CLASES', 'CURSOS_VERANO') AND location IS NULL;

UPDATE academic_events SET location = 'Sedes FIUBA (aula según cada asignatura)'
WHERE category IN ('EXAMENES', 'INTEGRADORAS');

UPDATE academic_events SET location = 'Aula Magna, Paseo Colón 850'
WHERE category = 'CHARLAS';

-- Cualquier otra fila existente (p. ej. ACTIVIDADES creadas a mano)
UPDATE academic_events SET location = 'Sede Paseo Colón 850'
WHERE location IS NULL;

ALTER TABLE academic_events ALTER COLUMN location SET NOT NULL;

ALTER TABLE academic_events DROP CONSTRAINT academic_events_category_check;
ALTER TABLE academic_events ADD CONSTRAINT academic_events_category_check CHECK (category IN (
    'CLASES', 'EXAMENES', 'INTEGRADORAS', 'INSCRIPCIONES',
    'TRAMITES', 'CURSOS_VERANO', 'CHARLAS', 'TALLERES', 'ACTIVIDADES'));
