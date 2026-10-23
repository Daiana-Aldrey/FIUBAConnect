package ar.edu.uba.fiuba.connect.calendar.infrastructure;

import ar.edu.uba.fiuba.connect.calendar.domain.UserEvent;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.Optional;

public interface UserEventRepository extends JpaRepository<UserEvent, Long> {
    List<UserEvent> findAllByUserIdOrderByStartDateAscEndDateAsc(Long userId);
    Optional<UserEvent> findByIdAndUserId(Long id, Long userId);
    boolean existsByUserIdAndAcademicEventId(Long userId, Long academicEventId);
}
