package ar.edu.uba.fiuba.connect.academic.application;

import java.time.LocalDate;
import java.util.List;

public record AcademicProgressUpdate(
        String planCode,
        List<Approved> approvedSubjects
) {
    public record Approved(
            String subjectCode,
            Integer grade,
            LocalDate approvedOn
    ) {}
}
