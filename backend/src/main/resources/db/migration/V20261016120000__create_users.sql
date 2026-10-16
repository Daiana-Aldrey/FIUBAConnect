
CREATE TABLE users (
    id          BIGSERIAL    PRIMARY KEY,
    google_id   VARCHAR(255) NOT NULL UNIQUE,   -- claim "sub" de Google (no cambia nunca)
    email       VARCHAR(255) NOT NULL UNIQUE,
    first_name  VARCHAR(50),
    last_name   VARCHAR(50),
    career      VARCHAR(100),
    phone       VARCHAR(30),
    bio         VARCHAR(300),
    created_at  TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at  TIMESTAMPTZ  NOT NULL DEFAULT now()
);
 
