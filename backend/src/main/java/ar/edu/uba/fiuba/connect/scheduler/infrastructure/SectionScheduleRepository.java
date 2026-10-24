package ar.edu.uba.fiuba.connect.scheduler.infrastructure;

import ar.edu.uba.fiuba.connect.scheduler.domain.SectionScheduleEntity;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SectionScheduleRepository extends JpaRepository<SectionScheduleEntity, Long> {
}