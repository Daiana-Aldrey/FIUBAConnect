package ar.edu.uba.fiuba.connect.reviews;

import java.time.LocalDate;

final class ReviewAge {
    static final int OLD_AFTER_SEMESTERS = 4;
    private ReviewAge() {}
    static boolean isOld(int year, int semester, LocalDate today) {
        int currentSemester = today.getMonthValue() <= 6 ? 1 : 2;
        return today.getYear() * 2L + currentSemester - (year * 2L + semester) >= OLD_AFTER_SEMESTERS;
    }
}
