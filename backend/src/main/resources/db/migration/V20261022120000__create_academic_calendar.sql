-- Eventos del calendario académico general (oficial FIUBA + eventos puntuales)
CREATE TABLE academic_events (
    id          BIGSERIAL   PRIMARY KEY,
    title       VARCHAR(200) NOT NULL,
    description TEXT,
    start_date  DATE         NOT NULL,
    end_date    DATE         NOT NULL,
    category    VARCHAR(30)  NOT NULL CHECK (category IN (
                     'CLASES', 'EXAMENES', 'INTEGRADORAS', 'INSCRIPCIONES',
                     'TRAMITES', 'CURSOS_VERANO', 'CHARLAS', 'ACTIVIDADES')),
    created_at  TIMESTAMPTZ  NOT NULL DEFAULT now()
);

CREATE INDEX idx_academic_events_dates ON academic_events(start_date, end_date);
CREATE INDEX idx_academic_events_category ON academic_events(category);

-- Agenda personal del usuario (eventos guardados del calendario académico)
CREATE TABLE user_agenda_events (
    id                  BIGSERIAL   PRIMARY KEY,
    user_id             BIGINT      NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    academic_event_id   BIGINT      NOT NULL REFERENCES academic_events(id) ON DELETE CASCADE,
    created_at          TIMESTAMPTZ NOT NULL DEFAULT now(),
    UNIQUE (user_id, academic_event_id)
);

CREATE INDEX idx_user_agenda_user ON user_agenda_events(user_id);
