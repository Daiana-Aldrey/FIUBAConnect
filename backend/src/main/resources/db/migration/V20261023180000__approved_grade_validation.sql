ALTER TABLE academic_approved_subjects
    DROP CONSTRAINT academic_approved_subjects_grade_check;

ALTER TABLE academic_approved_subjects
    ADD CONSTRAINT academic_approved_subjects_grade_check
    CHECK (grade BETWEEN 4 AND 10);
