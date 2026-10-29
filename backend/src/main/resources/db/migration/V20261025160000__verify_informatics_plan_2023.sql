-- Habilitar el catalogo curricular del Plan 2023, carrera 036.
-- Los codigos P23-* son identificadores internos, no codigos SIU.
-- La verificacion cubre el catalogo, no los requisitos adicionales de egreso.

DO $$
DECLARE
    total_materias INTEGER;
    total_cbc INTEGER;
    total_obligatorias INTEGER;
    total_electivas INTEGER;
    total_final INTEGER;
    creditos_cbc INTEGER;
    creditos_obligatorios INTEGER;
    creditos_final INTEGER;
    total_correlativas INTEGER;
    filas_actualizadas INTEGER;
BEGIN
    SELECT
        COUNT(*),
        COUNT(*) FILTER (WHERE category = 'CBC'),
        COUNT(*) FILTER (
            WHERE category = 'Materias Obligatorias'
        ),
        COUNT(*) FILTER (
            WHERE category = 'Materias Electivas'
        ),
        COUNT(*) FILTER (
            WHERE category = 'Fin de Carrera'
        ),
        COALESCE(SUM(credits) FILTER (
            WHERE category = 'CBC'
        ), 0),
        COALESCE(SUM(credits) FILTER (
            WHERE category = 'Materias Obligatorias'
        ), 0),
        COALESCE(SUM(credits) FILTER (
            WHERE category = 'Fin de Carrera'
        ), 0)
    INTO
        total_materias,
        total_cbc,
        total_obligatorias,
        total_electivas,
        total_final,
        creditos_cbc,
        creditos_obligatorios,
        creditos_final
    FROM academic_subjects
    WHERE career_code = '036'
      AND plan_code = '2023';

    SELECT COUNT(*)
    INTO total_correlativas
    FROM academic_prerequisites
    WHERE career_code = '036'
      AND plan_code = '2023';

    IF total_materias <> 53
       OR total_cbc <> 6
       OR total_obligatorias <> 24
       OR total_electivas <> 22
       OR total_final <> 1
       OR creditos_cbc <> 38
       OR creditos_obligatorios <> 152
       OR creditos_final <> 12
       OR total_correlativas <> 94
    THEN
        RAISE EXCEPTION
            'El catalogo del Plan 2023 no supera la validacion';
    END IF;

    UPDATE academic_catalog_reviews
    SET verified = TRUE
    WHERE career_code = '036'
      AND plan_code = '2023';

    GET DIAGNOSTICS filas_actualizadas = ROW_COUNT;

    IF filas_actualizadas <> 1 THEN
        RAISE EXCEPTION
            'No existe un unico registro de revision del Plan 2023';
    END IF;
END $$;
