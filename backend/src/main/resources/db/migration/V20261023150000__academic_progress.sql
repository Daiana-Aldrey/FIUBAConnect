CREATE TABLE academic_plans (
    career_code VARCHAR(3) NOT NULL REFERENCES careers(code),
    code VARCHAR(20) NOT NULL,
    name VARCHAR(100) NOT NULL,
    PRIMARY KEY (career_code, code)
);

INSERT INTO academic_plans (career_code, code, name)
SELECT code, 'unassigned', 'Plan sin identificar'
FROM careers;

INSERT INTO academic_plans (career_code, code, name) VALUES
    ('036', '1986', 'Plan 1986'),
    ('036', '2023', 'Plan 2023');

ALTER TABLE academic_subjects
    ADD COLUMN plan_code VARCHAR(20) NOT NULL DEFAULT 'unassigned';

ALTER TABLE academic_prerequisites
    ADD COLUMN plan_code VARCHAR(20) NOT NULL DEFAULT 'unassigned';

ALTER TABLE academic_approved_subjects
    ADD COLUMN plan_code VARCHAR(20) NOT NULL DEFAULT 'unassigned',
    ADD COLUMN grade SMALLINT CHECK (grade BETWEEN 1 AND 10),
    ADD COLUMN approved_on DATE;

ALTER TABLE academic_catalog_reviews
    ADD COLUMN plan_code VARCHAR(20) NOT NULL DEFAULT 'unassigned';

ALTER TABLE academic_prerequisites
    DROP CONSTRAINT academic_prerequisites_career_code_subject_code_fkey,
    DROP CONSTRAINT academic_prerequisites_career_code_required_code_fkey;

ALTER TABLE academic_approved_subjects
    DROP CONSTRAINT academic_approved_subjects_career_code_subject_code_fkey;

ALTER TABLE academic_subjects
    DROP CONSTRAINT academic_subjects_pkey;

ALTER TABLE academic_subjects
    ADD PRIMARY KEY (career_code, plan_code, code),
    ADD FOREIGN KEY (career_code, plan_code)
        REFERENCES academic_plans(career_code, code);

ALTER TABLE academic_prerequisites
    DROP CONSTRAINT academic_prerequisites_pkey;

ALTER TABLE academic_prerequisites
    ADD PRIMARY KEY (career_code, plan_code, subject_code, required_code),
    ADD FOREIGN KEY (career_code, plan_code, subject_code)
        REFERENCES academic_subjects(career_code, plan_code, code),
    ADD FOREIGN KEY (career_code, plan_code, required_code)
        REFERENCES academic_subjects(career_code, plan_code, code);

ALTER TABLE academic_approved_subjects
    DROP CONSTRAINT academic_approved_subjects_pkey;

ALTER TABLE academic_approved_subjects
    ADD PRIMARY KEY (user_id, career_code, plan_code, subject_code),
    ADD FOREIGN KEY (career_code, plan_code, subject_code)
        REFERENCES academic_subjects(career_code, plan_code, code);

ALTER TABLE academic_catalog_reviews
    DROP CONSTRAINT academic_catalog_reviews_pkey;

ALTER TABLE academic_catalog_reviews
    ADD PRIMARY KEY (career_code, plan_code),
    ADD FOREIGN KEY (career_code, plan_code)
        REFERENCES academic_plans(career_code, code);

CREATE TABLE academic_profiles (
    user_id BIGINT PRIMARY KEY REFERENCES users(id) ON DELETE CASCADE,
    career_code VARCHAR(3) NOT NULL,
    plan_code VARCHAR(20) NOT NULL,
    history_loaded BOOLEAN NOT NULL DEFAULT FALSE,
    FOREIGN KEY (career_code, plan_code)
        REFERENCES academic_plans(career_code, code)
);

ALTER TABLE academic_subjects
    ALTER COLUMN plan_code DROP DEFAULT;

ALTER TABLE academic_prerequisites
    ALTER COLUMN plan_code DROP DEFAULT;

ALTER TABLE academic_approved_subjects
    ALTER COLUMN plan_code DROP DEFAULT;

ALTER TABLE academic_catalog_reviews
    ALTER COLUMN plan_code DROP DEFAULT;
