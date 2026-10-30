CREATE TABLE section_reviews (
    id BIGSERIAL PRIMARY KEY,
    section_id BIGINT NOT NULL REFERENCES course_sections(id),
    author_id BIGINT REFERENCES users(id) ON DELETE SET NULL,
    rating SMALLINT NOT NULL CHECK (rating BETWEEN 1 AND 5),
    explanations SMALLINT CHECK (explanations BETWEEN 1 AND 5),
    workload SMALLINT CHECK (workload BETWEEN 1 AND 5),
    material SMALLINT CHECK (material BETWEEN 1 AND 5),
    organization SMALLINT CHECK (organization BETWEEN 1 AND 5),
    comment TEXT NOT NULL CHECK (length(trim(comment)) BETWEEN 1 AND 3000),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    UNIQUE (section_id, author_id)
);
CREATE INDEX idx_section_reviews_section_date ON section_reviews (section_id, created_at DESC, id DESC);
CREATE INDEX idx_section_reviews_author ON section_reviews (author_id);
CREATE INDEX idx_sections_subject_course ON course_sections (subject_id, course_code, academic_period_id);
