-- Renombrar tabla user_agenda_events a user_events
ALTER TABLE user_agenda_events RENAME TO user_events;

-- Renombrar índices asociados
ALTER INDEX idx_user_agenda_user RENAME TO idx_user_events_user;
ALTER INDEX idx_user_agenda_events_user_dates RENAME TO idx_user_events_user_dates;

-- Renombrar constraint
ALTER TABLE user_events DROP CONSTRAINT IF EXISTS user_agenda_events_dates_order;
ALTER TABLE user_events ADD CONSTRAINT user_events_dates_order CHECK (end_date >= start_date);