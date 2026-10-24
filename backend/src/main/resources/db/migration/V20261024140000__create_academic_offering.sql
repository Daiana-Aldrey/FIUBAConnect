ALTER TABLE personal_data
    DROP CONSTRAINT personal_data_career_code_fkey;

ALTER TABLE careers
    DROP CONSTRAINT careers_pkey;

ALTER TABLE careers
    ADD COLUMN id BIGSERIAL,
    ADD CONSTRAINT careers_pkey PRIMARY KEY (id),
    ADD CONSTRAINT careers_code_key UNIQUE (code);

ALTER TABLE personal_data
    ADD CONSTRAINT personal_data_career_code_fkey
        FOREIGN KEY (career_code) REFERENCES careers(code);

CREATE TABLE study_plans (
    id         BIGSERIAL PRIMARY KEY,
    career_id  BIGINT       NOT NULL REFERENCES careers(id),
    code       VARCHAR(20)  NOT NULL,
    name       VARCHAR(150) NOT NULL,
    is_active  BOOLEAN      NOT NULL,
    UNIQUE (career_id, code)
);

CREATE TABLE academic_periods (
    id          BIGSERIAL PRIMARY KEY,
    year        INTEGER NOT NULL,
    semester    INTEGER NOT NULL,
    start_date  DATE    NOT NULL,
    end_date    DATE    NOT NULL,
    UNIQUE (year, semester)
);

CREATE TABLE subjects (
    id             BIGSERIAL PRIMARY KEY,
    study_plan_id  BIGINT       NOT NULL REFERENCES study_plans(id),
    code           VARCHAR(20)  NOT NULL,
    name           VARCHAR(150) NOT NULL,
    department_code VARCHAR(2)  NOT NULL REFERENCES departments(code),
    UNIQUE (study_plan_id, code)
);

CREATE TABLE sections (
    id                 BIGSERIAL PRIMARY KEY,
    subject_id         BIGINT      NOT NULL REFERENCES subjects(id),
    academic_period_id BIGINT      NOT NULL REFERENCES academic_periods(id),
    course_code        VARCHAR(30) NOT NULL,
    capacity           INTEGER     NOT NULL,
    campus             VARCHAR(20) NOT NULL,
    modality           VARCHAR(30) NOT NULL
);

CREATE TABLE section_professors (
    section_id BIGINT       NOT NULL REFERENCES sections(id) ON DELETE CASCADE,
    professor  VARCHAR(150) NOT NULL,
    PRIMARY KEY (section_id, professor)
);

CREATE TABLE section_schedules (
    id          BIGSERIAL PRIMARY KEY,
    section_id  BIGINT      NOT NULL REFERENCES sections(id) ON DELETE CASCADE,
    day_of_week VARCHAR(16) NOT NULL,
    start_time  TIME        NOT NULL,
    end_time    TIME        NOT NULL,
    class_type  VARCHAR(30) NOT NULL
);