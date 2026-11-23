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

    /**
     * Materias que el estudiante tiene actualmente en estado "Cursando" (IN_PROGRESS)
     * dentro de su plan activo en la carrera.
     */
    @Query(value = """
            SELECT s.* FROM academic_subjects s
            JOIN academic_subject_courses asc_cur
              ON asc_cur.career_code = s.career_code
             AND asc_cur.plan_code = s.plan_code
             AND asc_cur.subject_code = s.code
            LEFT JOIN academic_profiles ap
              ON ap.user_id = asc_cur.user_id
             AND ap.career_code = asc_cur.career_code
            WHERE asc_cur.user_id = :userId
              AND asc_cur.career_code = :careerCode
              AND asc_cur.state = 'IN_PROGRESS'
              AND (ap.plan_code IS NULL OR asc_cur.plan_code = ap.plan_code)
              AND s.plan_code IN (
                  SELECT code FROM academic_plans
                  WHERE career_code = :careerCode AND enabled
              )
            """, nativeQuery = true)
    List<Subject> findInProgressByUserAndCareer(
            @Param("userId") Long userId,
            @Param("careerCode") String careerCode);
}
