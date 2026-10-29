package ar.edu.uba.fiuba.connect.scheduler.infrastructure;

import ar.edu.uba.fiuba.connect.scheduler.domain.AcademicPeriod;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface AcademicPeriodRepository extends JpaRepository<AcademicPeriod, Long> {

    Optional<AcademicPeriod> findFirstByOrderByYearDescSemesterDesc();

    Optional<AcademicPeriod> findByYearAndSemester(Integer year, Integer semester);
}
