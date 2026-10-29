ALTER TABLE IF EXISTS sections
    RENAME TO course_sections;

ALTER TABLE course_sections
    ADD CONSTRAINT course_sections_subject_period_code_key
        UNIQUE (subject_id, academic_period_id, course_code);

INSERT INTO academic_periods (year, semester, start_date, end_date)
VALUES (2026, 2, DATE '2026-08-01', DATE '2026-12-31')
ON CONFLICT (year, semester) DO NOTHING;

CREATE TABLE IF NOT EXISTS exchange_requests (
    id                 BIGSERIAL PRIMARY KEY,
    user_id            BIGINT      NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    subject_id         BIGINT      NOT NULL REFERENCES subjects(id) ON DELETE CASCADE,
    academic_period_id BIGINT      NOT NULL REFERENCES academic_periods(id) ON DELETE CASCADE,
    from_section_id    BIGINT      NOT NULL REFERENCES course_sections(id) ON DELETE CASCADE,
    to_section_id      BIGINT      NOT NULL REFERENCES course_sections(id) ON DELETE CASCADE,
    status             VARCHAR(20) NOT NULL,
    accepted_at        TIMESTAMPTZ,
    created_at         TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE IF NOT EXISTS exchange_matches (
    id           BIGSERIAL PRIMARY KEY,
    request_a_id BIGINT      NOT NULL UNIQUE REFERENCES exchange_requests(id) ON DELETE CASCADE,
    request_b_id BIGINT      NOT NULL UNIQUE REFERENCES exchange_requests(id) ON DELETE CASCADE,
    created_at   TIMESTAMPTZ NOT NULL DEFAULT now()
);
