-- Hora de inicio y fin opcionales: si son NULL el evento dura todo el día
ALTER TABLE academic_events
    ADD COLUMN start_time TIME,
    ADD COLUMN end_time   TIME;

ALTER TABLE user_events
    ADD COLUMN start_time TIME,
    ADD COLUMN end_time   TIME;
