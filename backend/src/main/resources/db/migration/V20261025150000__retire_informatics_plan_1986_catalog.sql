-- Retirar el catalogo deshabilitado del Plan 1986.
-- Conservar el registro del plan y cualquier historial existente.
-- Si hay aprobaciones historicas, no eliminar materias ni correlatividades.

DO $$
BEGIN
    IF EXISTS (
        SELECT 1
        FROM academic_approved_subjects
        WHERE career_code = '036'
          AND plan_code = '1986'
    ) THEN
        RAISE NOTICE
            'Plan 1986: catalogo conservado por existir aprobaciones historicas';
    ELSE
        DELETE FROM academic_prerequisites
        WHERE career_code = '036'
          AND plan_code = '1986';

        DELETE FROM academic_subjects
        WHERE career_code = '036'
          AND plan_code = '1986';
    END IF;
END $$;
