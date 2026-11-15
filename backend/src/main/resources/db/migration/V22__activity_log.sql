-- V21__activity_log.sql
-- Tabla de actividad del usuario: acciones propias y visitas propias.
-- Sirve para el centro de actividad "Mi actividad", separado de notificaciones
-- (que son acciones de otros sobre ti).

CREATE TABLE activity_log (
    id              BIGSERIAL    PRIMARY KEY,
    user_id         BIGINT       NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    action_type     VARCHAR(30)  NOT NULL,
    target_type     VARCHAR(30)  NOT NULL,
    target_id       BIGINT       NOT NULL,
    subject_code    VARCHAR(20),
    metadata        JSONB      NOT NULL DEFAULT '{}',
    created_at      TIMESTAMPTZ  NOT NULL DEFAULT now(),

    CONSTRAINT activity_log_type_check CHECK (action_type IN (
        'POST_CREATED',
        'COMMENT_CREATED',
        'POST_RATED',
        'CONNECTION_REQUEST_SENT',
        'CONNECTION_ACCEPTED',
        'CONNECTION_REJECTED',
        'MATCH_FOUND',
        'REVIEW_PUBLISHED',
        'AGENDA_EVENT_CREATED',
        'FILE_UPLOADED'
    ))
);

CREATE INDEX idx_activity_log_user_created
    ON activity_log (user_id, created_at DESC);

CREATE INDEX idx_activity_log_user_type
    ON activity_log (user_id, action_type, created_at DESC);

CREATE INDEX idx_activity_log_target
    ON activity_log (target_type, target_id);
