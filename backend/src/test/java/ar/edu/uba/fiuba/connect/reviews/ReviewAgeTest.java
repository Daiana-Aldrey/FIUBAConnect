package ar.edu.uba.fiuba.connect.reviews;
import org.junit.jupiter.api.Test;
import java.time.LocalDate;
import static org.junit.jupiter.api.Assertions.*;
class ReviewAgeTest {
    @Test void usesExperiencePeriodAndFourSemesterBoundary() {
        var today = LocalDate.of(2026,10,30);
        assertTrue(ReviewAge.isOld(2024,2,today));
        assertFalse(ReviewAge.isOld(2025,1,today));
        assertTrue(ReviewAge.isOld(2022,2,today));
        assertFalse(ReviewAge.isOld(2027,1,today));
    }
    @Test void changesBoundaryAtSemesterRollover() {
        assertFalse(ReviewAge.isOld(2024,2,LocalDate.of(2026,6,30)));
        assertTrue(ReviewAge.isOld(2024,2,LocalDate.of(2026,7,1)));
    }
}
