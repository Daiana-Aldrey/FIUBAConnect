package ar.edu.uba.fiuba.connect.scheduler.infrastructure;

import ar.edu.uba.fiuba.connect.scheduler.domain.SectionScheduleEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface SectionScheduleRepository extends JpaRepository<SectionScheduleEntity, Long> {

    List<SectionScheduleEntity> findBySection_AcademicPeriod_Id(Long academicPeriodId);

    List<SectionScheduleEntity> findAllBySection_IdIn(List<Long> sectionIds);
}
