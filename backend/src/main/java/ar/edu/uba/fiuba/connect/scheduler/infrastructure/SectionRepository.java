package ar.edu.uba.fiuba.connect.scheduler.infrastructure;

import ar.edu.uba.fiuba.connect.scheduler.domain.SectionEntity;
import ar.edu.uba.fiuba.connect.scheduler.domain.AcademicPeriod;
import ar.edu.uba.fiuba.connect.scheduler.domain.Subject;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SectionRepository extends JpaRepository<SectionEntity, Long> {
	boolean existsByAcademicPeriodAndSubjectAndCourseCode(
			AcademicPeriod academicPeriod,
			Subject subject,
			String courseCode);
}