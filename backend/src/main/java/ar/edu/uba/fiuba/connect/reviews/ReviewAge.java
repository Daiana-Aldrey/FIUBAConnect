package ar.edu.uba.fiuba.connect.reviews;

import java.time.LocalDate;

final class ReviewAge {
    static final int OLD_AFTER_SEMESTERS = 4;
    private ReviewAge() {}
    static long maxOldSemesterIndex(LocalDate today) {
        int currentSemester = today.getMonthValue() <= 6 ? 1 : 2;
        return today.getYear() * 2L + currentSemester - OLD_AFTER_SEMESTERS;
    }
    static boolean isOld(int year, int semester, LocalDate today) {
        return year * 2L + semester <= maxOldSemesterIndex(today);
    }
}
