package ar.edu.uba.fiuba.connect.calendar.infrastructure;

import ar.edu.uba.fiuba.connect.calendar.domain.AcademicEvent;
import org.springframework.data.jpa.repository.JpaRepository;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface AcademicEventRepository extends JpaRepository<AcademicEvent, Long> {
    List<AcademicEvent> findAllByOrderByStartDateAscEndDateAsc();
    List<AcademicEvent> findByStartDateLessThanEqualAndEndDateGreaterThanEqualOrderByStartDateAsc(
            LocalDate end, LocalDate start);
    Optional<AcademicEvent> findFirstByTitleAndStartDateAndEndDate(String title, LocalDate start, LocalDate end);
}
