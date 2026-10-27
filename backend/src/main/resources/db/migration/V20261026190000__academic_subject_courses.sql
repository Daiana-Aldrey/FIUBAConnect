CREATE TABLE academic_subject_courses (
    user_id BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    career_code VARCHAR(3) NOT NULL,
    plan_code VARCHAR(20) NOT NULL,
    subject_code VARCHAR(20) NOT NULL,
    state VARCHAR(16) NOT NULL
        CHECK (state IN ('IN_PROGRESS', 'COMPLETED')),
    grade SMALLINT CHECK (grade BETWEEN 1 AND 10),
    completed_on DATE,
    PRIMARY KEY (user_id, career_code, plan_code, subject_code),
    FOREIGN KEY (career_code, plan_code, subject_code)
        REFERENCES academic_subjects(career_code, plan_code, code),
    CHECK (
        state = 'COMPLETED'
        OR (grade IS NULL AND completed_on IS NULL)
    )
);
