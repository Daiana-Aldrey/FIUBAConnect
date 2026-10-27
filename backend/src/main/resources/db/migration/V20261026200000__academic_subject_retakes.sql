-- Registrar recursadas independientemente del estado actual.
-- Se conservan cuando una materia pasa a estar aprobada.

CREATE TABLE academic_subject_retakes (
    user_id BIGINT NOT NULL
        REFERENCES users(id) ON DELETE CASCADE,
    career_code VARCHAR(3) NOT NULL,
    plan_code VARCHAR(20) NOT NULL,
    subject_code VARCHAR(20) NOT NULL,

    PRIMARY KEY (
        user_id,
        career_code,
        plan_code,
        subject_code
    ),

    FOREIGN KEY (
        career_code,
        plan_code,
        subject_code
    )
    REFERENCES academic_subjects(
        career_code,
        plan_code,
        code
    )
);
