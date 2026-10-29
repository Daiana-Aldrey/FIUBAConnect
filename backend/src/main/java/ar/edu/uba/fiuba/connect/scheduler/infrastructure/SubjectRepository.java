package ar.edu.uba.fiuba.connect.scheduler.infrastructure;

import ar.edu.uba.fiuba.connect.scheduler.domain.StudyPlan;
import ar.edu.uba.fiuba.connect.scheduler.domain.Subject;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.Optional;
import java.util.List;


public interface SubjectRepository extends JpaRepository<Subject, Long> {
    Optional<Subject> findByCodeAndStudyPlan(String code, StudyPlan studyPlan);

    List<Subject> findByStudyPlanIdIn(List<Long> planIds);

}