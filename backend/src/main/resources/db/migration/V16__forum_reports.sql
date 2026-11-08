-- US 24: reportes de publicaciones y comentarios.
CREATE TABLE forum_reports (
    id BIGSERIAL PRIMARY KEY,
    reporter_id BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    post_id BIGINT REFERENCES posts(id) ON DELETE CASCADE,
    comment_id BIGINT REFERENCES comments(id) ON DELETE CASCADE,
    reason VARCHAR(30) NOT NULL,
    description VARCHAR(300),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),

    CONSTRAINT forum_reports_single_target CHECK (
        (post_id IS NOT NULL) <> (comment_id IS NOT NULL)
    ),

    CONSTRAINT forum_reports_valid_reason CHECK (
        reason IN (
            'OFFENSIVE_CONTENT',
            'SPAM',
            'OFF_TOPIC',
            'MISLEADING_INFORMATION',
            'OTHER'
        )
    ),

    CONSTRAINT forum_reports_unique_post
        UNIQUE (post_id, reporter_id, reason),

    CONSTRAINT forum_reports_unique_comment
        UNIQUE (comment_id, reporter_id, reason)
);
