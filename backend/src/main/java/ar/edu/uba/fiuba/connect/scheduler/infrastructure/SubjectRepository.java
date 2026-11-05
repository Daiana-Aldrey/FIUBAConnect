package ar.edu.uba.fiuba.connect.scheduler.infrastructure;

import ar.edu.uba.fiuba.connect.scheduler.domain.Subject;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface SubjectRepository extends JpaRepository<Subject, Long> {

    Optional<Subject> findByCareerCodeAndPlanCodeAndCode(
            String careerCode, String planCode, String code);

    /**
     * Materias de los planes habilitados de la carrera en academic_plans
     * (equivalente al viejo filtro de planes activos).
     */
    @Query(value = """
            SELECT s.* FROM academic_subjects s
            WHERE s.career_code = :careerCode
              AND s.plan_code IN (
                  SELECT code FROM academic_plans
                  WHERE career_code = :careerCode AND enabled
              )
            """, nativeQuery = true)
    List<Subject> findEnabledByCareer(@Param("careerCode") String careerCode);
}
