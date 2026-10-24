package ar.edu.uba.fiuba.connect.scheduler.infrastructure;

import ar.edu.uba.fiuba.connect.scheduler.domain.AcademicPeriod;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AcademicPeriodRepository extends JpaRepository<AcademicPeriod, Long> {
}