package ar.edu.uba.fiuba.connect.scheduler.infrastructure;

import ar.edu.uba.fiuba.connect.scheduler.domain.StudyPlan;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface StudyPlanRepository extends JpaRepository<StudyPlan, Long> {

    @Query("select plan from StudyPlan plan where plan.career.code = :careerCode and plan.isActive = true")
    List<StudyPlan> findActiveByCareerCode(@Param("careerCode") String careerCode);
}
