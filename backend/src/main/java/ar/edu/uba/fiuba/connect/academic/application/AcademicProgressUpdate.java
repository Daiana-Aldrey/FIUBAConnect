package ar.edu.uba.fiuba.connect.academic.application;

import java.time.LocalDate;
import java.util.List;

public record AcademicProgressUpdate(
        String planCode,
        List<Approved> approvedSubjects,
        List<Course> courses,
        List<String> retakenSubjects
) {
    public AcademicProgressUpdate(
            String planCode,
            List<Approved> approvedSubjects
    ) {
        this(planCode, approvedSubjects, List.of(), List.of());
    }

    public AcademicProgressUpdate(
            String planCode,
            List<Approved> approvedSubjects,
            List<Course> courses
    ) {
        this(planCode, approvedSubjects, courses, List.of());
    }

    public record Approved(
            String subjectCode,
            Integer grade,
            LocalDate approvedOn
    ) {}

    public record Course(
            String subjectCode,
            String state,
            Integer grade,
            LocalDate completedOn
    ) {}
}
