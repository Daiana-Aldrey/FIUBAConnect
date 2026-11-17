-- V23__activity_log_exchange_request.sql
-- Agrega EXCHANGE_REQUEST_SENT a los tipos de acción permitidos en activity_log
-- para poder registrar las solicitudes de cambio de comisión en el historial
-- de actividad del usuario.

ALTER TABLE activity_log
    DROP CONSTRAINT activity_log_type_check;

ALTER TABLE activity_log
    ADD CONSTRAINT activity_log_type_check CHECK (action_type IN (
        'POST_CREATED',
        'COMMENT_CREATED',
        'POST_RATED',
        'CONNECTION_REQUEST_SENT',
        'CONNECTION_ACCEPTED',
        'CONNECTION_REJECTED',
        'MATCH_FOUND',
        'REVIEW_PUBLISHED',
        'AGENDA_EVENT_CREATED',
        'FILE_UPLOADED',
        'EXCHANGE_REQUEST_SENT'
    ));
