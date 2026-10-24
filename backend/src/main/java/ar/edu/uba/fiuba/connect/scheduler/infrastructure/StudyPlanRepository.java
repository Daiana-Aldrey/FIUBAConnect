package ar.edu.uba.fiuba.connect.scheduler.infrastructure;

import ar.edu.uba.fiuba.connect.scheduler.domain.StudyPlan;
import ar.edu.uba.fiuba.connect.career.domain.Career;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface StudyPlanRepository extends JpaRepository<StudyPlan, Long> {
	Optional<StudyPlan> findByCareerAndCode(Career career, String code);
}