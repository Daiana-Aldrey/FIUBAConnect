ALTER TABLE academic_events
    ALTER COLUMN category TYPE VARCHAR(50);

UPDATE academic_events
SET description = ''
WHERE description IS NULL;

ALTER TABLE academic_events
    ALTER COLUMN description SET DEFAULT '',
    ALTER COLUMN description SET NOT NULL,
    ADD CONSTRAINT academic_events_dates_order CHECK (end_date >= start_date);

ALTER TABLE user_agenda_events
    ADD COLUMN title VARCHAR(200),
    ADD COLUMN description TEXT,
    ADD COLUMN start_date DATE,
    ADD COLUMN end_date DATE,
    ADD COLUMN category VARCHAR(50),
    ADD COLUMN color VARCHAR(20);

UPDATE user_agenda_events agenda
SET title = academic.title,
    description = COALESCE(academic.description, ''),
    start_date = academic.start_date,
    end_date = academic.end_date,
    category = academic.category,
    color = CASE academic.category
        WHEN 'EXAMENES' THEN '#8a2d22'
        WHEN 'INTEGRADORAS' THEN '#8a2d22'
        WHEN 'INSCRIPCIONES' THEN '#7863b5'
        WHEN 'TRAMITES' THEN '#9a663f'
        WHEN 'CHARLAS' THEN '#4479ac'
        ELSE '#1f5a47'
    END
FROM academic_events academic
WHERE agenda.academic_event_id = academic.id;

ALTER TABLE user_agenda_events
    ALTER COLUMN academic_event_id DROP NOT NULL,
    ALTER COLUMN title SET NOT NULL,
    ALTER COLUMN description SET NOT NULL,
    ALTER COLUMN start_date SET NOT NULL,
    ALTER COLUMN end_date SET NOT NULL,
    ALTER COLUMN category SET NOT NULL,
    ALTER COLUMN color SET NOT NULL,
    ADD CONSTRAINT user_agenda_events_dates_order CHECK (end_date >= start_date);

CREATE INDEX idx_user_agenda_events_user_dates
    ON user_agenda_events (user_id, start_date, end_date);
