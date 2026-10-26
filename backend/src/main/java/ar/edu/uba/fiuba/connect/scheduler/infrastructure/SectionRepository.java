package ar.edu.uba.fiuba.connect.scheduler.infrastructure;

import ar.edu.uba.fiuba.connect.scheduler.domain.SectionEntity;
import ar.edu.uba.fiuba.connect.scheduler.domain.AcademicPeriod;
import ar.edu.uba.fiuba.connect.scheduler.domain.Subject;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface SectionRepository extends JpaRepository<SectionEntity, Long> {

    List<SectionEntity> findByAcademicPeriod_Id(Long academicPeriodId);

    Optional<SectionEntity> findBySubject_IdAndAcademicPeriod_IdAndCourseCode(
            Long subjectId, Long academicPeriodId, String courseCode);

    boolean existsByAcademicPeriodAndSubjectAndCourseCode(
            AcademicPeriod academicPeriod,
            Subject subject,
            String courseCode);
}
