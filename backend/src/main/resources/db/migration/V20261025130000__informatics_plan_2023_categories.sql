-- Clasificacion del Plan 2023 de Ingenieria Informatica.
-- La clasificacion es informativa y no determina por si sola el egreso.
-- Los CBC se clasificaron en la migracion anterior.

UPDATE academic_subjects
SET category = 'Materias Obligatorias'
WHERE career_code = '036'
  AND plan_code = '2023'
  AND code IN ('P23-AED', 'P23-AL', 'P23-AM2', 'P23-BD', 'P23-CONC', 'P23-DATA', 'P23-EBT1', 'P23-EBT2', 'P23-FIS', 'P23-FPROG', 'P23-GDSI', 'P23-IDS', 'P23-IS1', 'P23-IS2', 'P23-NUM', 'P23-ORG', 'P23-PAR', 'P23-PROB', 'P23-RED', 'P23-SD1', 'P23-SEC', 'P23-SO', 'P23-TALG', 'P23-TALL');

UPDATE academic_subjects
SET category = 'Materias Electivas'
WHERE career_code = '036'
  AND plan_code = '2023'
  AND code IN ('P23-AM3', 'P23-ARQ', 'P23-COMP', 'P23-COMPU', 'P23-CRAN', 'P23-CRI1', 'P23-CRI2', 'P23-DL', 'P23-FMCR', 'P23-GAME', 'P23-INDAT', 'P23-INFO', 'P23-INV', 'P23-LC1', 'P23-LC2', 'P23-ML', 'P23-NETC', 'P23-OPTC', 'P23-QCOMP', 'P23-RL', 'P23-SD2', 'P23-SIM');

UPDATE academic_subjects
SET category = 'Fin de Carrera'
WHERE career_code = '036'
  AND plan_code = '2023'
  AND code IN ('P23-TIF');

-- Verificar que se clasificaron todas las materias.
DO $$
BEGIN
    IF (
        SELECT COUNT(*)
        FROM academic_subjects
        WHERE career_code = '036'
          AND plan_code = '2023'
          AND category <> 'Sin clasificar'
    ) <> 53 THEN
        RAISE EXCEPTION 'Clasificacion incompleta del Plan 2023';
    END IF;
END $$;
