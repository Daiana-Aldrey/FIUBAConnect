package ar.edu.uba.fiuba.connect.calendar.infrastructure;

import ar.edu.uba.fiuba.connect.calendar.domain.UserEvent;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.util.List;
import java.util.Optional;

public interface UserEventRepository extends JpaRepository<UserEvent, Long> {
    List<UserEvent> findAllByUserIdOrderByStartDateAscEndDateAsc(Long userId);
    Optional<UserEvent> findByIdAndUserId(Long id, Long userId);
    boolean existsByUserIdAndAcademicEventId(Long userId, Long academicEventId);

    /** Borra los eventos personales de una categoría (ej. los bloques de cursada del Planificador). */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("DELETE FROM UserEvent e WHERE e.user.id = :userId AND e.academicEvent IS NULL AND e.category = :category")
    int deletePersonalByCategory(@Param("userId") Long userId, @Param("category") String category);
}
