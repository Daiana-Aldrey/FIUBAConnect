CREATE TABLE academic_subjects (
    career_code VARCHAR(3) NOT NULL REFERENCES careers(code),
    code VARCHAR(20) NOT NULL,
    name VARCHAR(160) NOT NULL,
    PRIMARY KEY (career_code, code)
);

CREATE TABLE academic_prerequisites (
    career_code VARCHAR(3) NOT NULL,
    subject_code VARCHAR(20) NOT NULL,
    required_code VARCHAR(20) NOT NULL,
    PRIMARY KEY (career_code, subject_code, required_code),
    FOREIGN KEY (career_code, subject_code)
        REFERENCES academic_subjects(career_code, code),
    FOREIGN KEY (career_code, required_code)
        REFERENCES academic_subjects(career_code, code),
    CHECK (subject_code <> required_code)
);

CREATE TABLE academic_approved_subjects (
    user_id BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    career_code VARCHAR(3) NOT NULL,
    subject_code VARCHAR(20) NOT NULL,
    PRIMARY KEY (user_id, career_code, subject_code),
    FOREIGN KEY (career_code, subject_code)
        REFERENCES academic_subjects(career_code, code)
);

CREATE TABLE academic_catalog_reviews (
    career_code VARCHAR(3) PRIMARY KEY REFERENCES careers(code),
    verified BOOLEAN NOT NULL DEFAULT FALSE
);
