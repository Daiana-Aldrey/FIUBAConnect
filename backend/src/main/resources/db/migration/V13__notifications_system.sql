-- V13: Upgrade notifications system, preferences and following

-- 1. Relax notifications table check constraint to support all notification types
ALTER TABLE notifications DROP CONSTRAINT IF EXISTS notifications_type_check;

-- 2. Allow actor_id, post_id, and comment_id to be nullable
ALTER TABLE notifications ALTER COLUMN actor_id DROP NOT NULL;
ALTER TABLE notifications ALTER COLUMN post_id DROP NOT NULL;
ALTER TABLE notifications ALTER COLUMN comment_id DROP NOT NULL;

-- 3. Add title, message, link_url, and reference_id to notifications
ALTER TABLE notifications ADD COLUMN IF NOT EXISTS title VARCHAR(255) NOT NULL DEFAULT '';
ALTER TABLE notifications ADD COLUMN IF NOT EXISTS message TEXT;
ALTER TABLE notifications ADD COLUMN IF NOT EXISTS link_url VARCHAR(500) NOT NULL DEFAULT '';
ALTER TABLE notifications ADD COLUMN IF NOT EXISTS reference_id VARCHAR(100);

-- Populate title and link_url for existing rows
UPDATE notifications
SET title = CASE
        WHEN title = '' THEN 'Nuevo comentario en tu publicación'
        ELSE title
    END,
    link_url = CASE
        WHEN link_url = '' AND post_id IS NOT NULL THEN '/foros/p/' || post_id
        ELSE link_url
    END;

-- 4. Notification preferences table
CREATE TABLE IF NOT EXISTS notification_preferences (
    user_id BIGINT NOT NULL PRIMARY KEY REFERENCES users(id) ON DELETE CASCADE,
    connection_requests_enabled BOOLEAN NOT NULL DEFAULT TRUE,
    connection_accepted_enabled BOOLEAN NOT NULL DEFAULT TRUE,
    messages_enabled BOOLEAN NOT NULL DEFAULT TRUE,
    matches_enabled BOOLEAN NOT NULL DEFAULT TRUE,
    match_updates_enabled BOOLEAN NOT NULL DEFAULT TRUE,
    content_comments_enabled BOOLEAN NOT NULL DEFAULT TRUE,
    followed_content_enabled BOOLEAN NOT NULL DEFAULT TRUE,
    academic_reminders_enabled BOOLEAN NOT NULL DEFAULT TRUE,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

-- 5. Followed subjects and professorships
CREATE TABLE IF NOT EXISTS followed_subjects (
    user_id BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    subject_code VARCHAR(10) NOT NULL REFERENCES forum_subjects(code) ON DELETE CASCADE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (user_id, subject_code)
);

CREATE TABLE IF NOT EXISTS followed_professorships (
    user_id BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    professorship_id BIGINT NOT NULL REFERENCES professorships(id) ON DELETE CASCADE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (user_id, professorship_id)
);

CREATE INDEX IF NOT EXISTS idx_followed_subjects_user ON followed_subjects (user_id);
CREATE INDEX IF NOT EXISTS idx_followed_professorships_user ON followed_professorships (user_id);
CREATE INDEX IF NOT EXISTS idx_notifications_type ON notifications (type);
