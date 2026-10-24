package ar.edu.uba.fiuba.connect.scheduler.application;

import ar.edu.uba.fiuba.connect.department.domain.Department;
import ar.edu.uba.fiuba.connect.scheduler.application.service.OfferParserService;
import ar.edu.uba.fiuba.connect.scheduler.domain.AcademicPeriod;
import ar.edu.uba.fiuba.connect.scheduler.domain.Modality;
import ar.edu.uba.fiuba.connect.scheduler.domain.SchedulePlan;
import ar.edu.uba.fiuba.connect.scheduler.domain.SectionEntity;
import ar.edu.uba.fiuba.connect.scheduler.domain.SectionScheduleEntity;
import ar.edu.uba.fiuba.connect.scheduler.domain.StudyPlan;
import ar.edu.uba.fiuba.connect.scheduler.domain.Subject;
import ar.edu.uba.fiuba.connect.scheduler.infrastructure.SectionRepository;
import ar.edu.uba.fiuba.connect.scheduler.infrastructure.SectionScheduleRepository;
import ar.edu.uba.fiuba.connect.scheduler.infrastructure.SubjectRepository;
import ar.edu.uba.fiuba.connect.scheduler.infrastructure.parser.ParserProvisorio;
import ar.edu.uba.fiuba.connect.user.domain.Campus;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.DayOfWeek;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.same;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class OfferParserServiceIntegrationTest {

    @Test
    @DisplayName("Debe parsear e ingestar comisiones con el departamento por defecto")
    void shouldParseAndIngestOffering() {
    SubjectRepository subjectRepository = mock(SubjectRepository.class);
    SectionRepository sectionRepository = mock(SectionRepository.class);
    SectionScheduleRepository scheduleRepository = mock(SectionScheduleRepository.class);
    StudyPlan plan = mock(StudyPlan.class);
    AcademicPeriod period = mock(AcademicPeriod.class);
    Department defaultDepartment = mock(Department.class);
    OfferParserService service = new OfferParserService(
        new ParserProvisorio(), subjectRepository, sectionRepository, scheduleRepository);

    when(subjectRepository.findByCodeAndStudyPlan(eq("TA045"), same(plan)))
        .thenReturn(Optional.empty());
    when(subjectRepository.save(any(Subject.class)))
        .thenAnswer(invocation -> invocation.getArgument(0));
    when(sectionRepository.save(any(SectionEntity.class)))
        .thenAnswer(invocation -> invocation.getArgument(0));

    String rawPdfText = """
        TA045 Taller de Programación
        Comisión Curso 01 - Azcurra
        Cupo: 40
        Sede: PASEO_COLON
        Modalidad: PRESENCIAL
        Viernes 18:00-22:00 (Práctica)
        """;

    int ingestedCount = service.parseAndIngestText(rawPdfText, period, plan, defaultDepartment);

    assertThat(ingestedCount).isEqualTo(1);

    var subjectCaptor = org.mockito.ArgumentCaptor.forClass(Subject.class);
    verify(subjectRepository).save(subjectCaptor.capture());
    assertThat(subjectCaptor.getValue().getCode()).isEqualTo("TA045");
    assertThat(subjectCaptor.getValue().getDepartment()).isSameAs(defaultDepartment);

    var sectionCaptor = org.mockito.ArgumentCaptor.forClass(SectionEntity.class);
    verify(sectionRepository).save(sectionCaptor.capture());
    assertThat(sectionCaptor.getValue().getCourseCode()).isEqualTo("01");
    assertThat(sectionCaptor.getValue().getCapacity()).isEqualTo(40);
    assertThat(sectionCaptor.getValue().getCampus()).isEqualTo(Campus.PASEO_COLON);
    assertThat(sectionCaptor.getValue().getModality()).isEqualTo(Modality.PRESENCIAL.name());

    var scheduleCaptor = org.mockito.ArgumentCaptor.forClass(SectionScheduleEntity.class);
    verify(scheduleRepository).save(scheduleCaptor.capture());
    assertThat(scheduleCaptor.getValue().getDayOfWeek()).isEqualTo(DayOfWeek.FRIDAY);
    }
}