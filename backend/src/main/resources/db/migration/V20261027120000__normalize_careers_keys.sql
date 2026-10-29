-- Bases que corrieron la primera versión de V20261024140000 quedaron con
-- careers_pkey sobre id y careers_code_key sobre code. Esa versión fallaba en
-- bases nuevas, así que se corrigió para dejar code como PK e id como UNIQUE.
-- Esta migración lleva las bases viejas al mismo esquema final; en las nuevas no hace nada.
DO $$
DECLARE
    fk RECORD;
    fks TEXT[] := '{}';
    fk_def TEXT;
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM pg_constraint c
        JOIN pg_attribute a ON a.attrelid = c.conrelid AND a.attnum = c.conkey[1]
        WHERE c.conrelid = 'careers'::regclass
          AND c.conname = 'careers_pkey'
          AND a.attname = 'id'
    ) THEN
        RETURN;
    END IF;

    -- Las FKs dependen de los índices que hay que reemplazar: se guardan, se borran y se recrean
    FOR fk IN
        SELECT conrelid::regclass AS tbl, conname, pg_get_constraintdef(oid) AS def
        FROM pg_constraint
        WHERE contype = 'f' AND confrelid = 'careers'::regclass
    LOOP
        fks := fks || format('ALTER TABLE %s ADD CONSTRAINT %I %s', fk.tbl, fk.conname, fk.def);
        EXECUTE format('ALTER TABLE %s DROP CONSTRAINT %I', fk.tbl, fk.conname);
    END LOOP;

    ALTER TABLE careers DROP CONSTRAINT careers_pkey;
    ALTER TABLE careers DROP CONSTRAINT careers_code_key;
    ALTER TABLE careers
        ADD CONSTRAINT careers_pkey PRIMARY KEY (code),
        ADD CONSTRAINT careers_id_key UNIQUE (id);

    FOREACH fk_def IN ARRAY fks LOOP
        EXECUTE fk_def;
    END LOOP;
END $$;
