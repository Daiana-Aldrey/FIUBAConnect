-- Preferencias e intereses que cada usuario elige al completar el onboarding.

CREATE TABLE preferences (
    id          BIGSERIAL   PRIMARY KEY,
    user_id     BIGINT      NOT NULL UNIQUE REFERENCES users(id) ON DELETE CASCADE,
    campus      VARCHAR(20) NOT NULL CHECK (campus IN ('PASEO_COLON', 'LAS_HERAS')),
    shift       VARCHAR(10) NOT NULL CHECK (shift IN ('MANANA', 'TARDE', 'NOCHE')),
    created_at  TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE interests (
    id          BIGSERIAL   PRIMARY KEY,
    user_id     BIGINT      NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    interest    VARCHAR(30) NOT NULL CHECK (interest IN (
                    'DEPORTES', 'PROYECTOS', 'TUTORIAS', 'DESARROLLO',
                    'INVESTIGACION', 'CULTURA', 'EMPRENDIMIENTOS', 'IDIOMAS')),
    created_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
    UNIQUE (user_id, interest)
);
