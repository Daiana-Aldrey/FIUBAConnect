package ar.edu.uba.fiuba.connect.scheduler.engine;

import ar.edu.uba.fiuba.connect.scheduler.application.service.OfferParserService;
import ar.edu.uba.fiuba.connect.scheduler.domain.AcademicPeriod;
import ar.edu.uba.fiuba.connect.scheduler.domain.Modality;
import ar.edu.uba.fiuba.connect.scheduler.domain.SectionEntity;
import ar.edu.uba.fiuba.connect.scheduler.domain.SectionScheduleEntity;
import ar.edu.uba.fiuba.connect.scheduler.domain.Subject;
import ar.edu.uba.fiuba.connect.scheduler.infrastructure.SectionRepository;
import ar.edu.uba.fiuba.connect.scheduler.infrastructure.SectionScheduleRepository;
import ar.edu.uba.fiuba.connect.scheduler.infrastructure.SubjectRepository;
import ar.edu.uba.fiuba.connect.scheduler.infrastructure.parser.ParserProvisorio;
import ar.edu.uba.fiuba.connect.user.domain.Campus;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.DayOfWeek;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class OfferParserServiceIntegrationTest {

    private static final String RAW_OFFER = """
        TA045 Taller de Programación
        Comisión Curso 01 - Azcurra
        Cupo: 40
        Sede: PASEO_COLON
        Modalidad: PRESENCIAL
        Viernes 18:00-22:00 (Práctica)
        """;

    private final SubjectRepository subjectRepository = mock(SubjectRepository.class);
    private final SectionRepository sectionRepository = mock(SectionRepository.class);
    private final SectionScheduleRepository scheduleRepository = mock(SectionScheduleRepository.class);
    private final OfferParserService service = new OfferParserService(
            new ParserProvisorio(), subjectRepository, sectionRepository, scheduleRepository);

    @Test
    @DisplayName("Debe ingestar la comisión cuando la materia está en el catálogo")
    void shouldParseAndIngestOffering() {
        AcademicPeriod period = mock(AcademicPeriod.class);
        Subject subject = new Subject("036", "2023", "TA045", "Taller de Programación");

        when(subjectRepository.findByCareerCodeAndPlanCodeAndCode("036", "2023", "TA045"))
                .thenReturn(Optional.of(subject));
        when(sectionRepository.save(any(SectionEntity.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        int ingestedCount = service.parseAndIngestText(RAW_OFFER, period, "036", "2023");

        assertThat(ingestedCount).isEqualTo(1);

        var sectionCaptor = org.mockito.ArgumentCaptor.forClass(SectionEntity.class);
        verify(sectionRepository).save(sectionCaptor.capture());
        assertThat(sectionCaptor.getValue().getSubject()).isSameAs(subject);
        assertThat(sectionCaptor.getValue().getCourseCode()).isEqualTo("01");
        assertThat(sectionCaptor.getValue().getCapacity()).isEqualTo(40);
        assertThat(sectionCaptor.getValue().getCampus()).isEqualTo(Campus.PASEO_COLON);
        assertThat(sectionCaptor.getValue().getModality()).isEqualTo(Modality.PRESENCIAL.name());

        var scheduleCaptor = org.mockito.ArgumentCaptor.forClass(SectionScheduleEntity.class);
        verify(scheduleRepository).save(scheduleCaptor.capture());
        assertThat(scheduleCaptor.getValue().getDayOfWeek()).isEqualTo(DayOfWeek.FRIDAY);
    }

    @Test
    @DisplayName("Debe descartar la comisión cuando la materia no está en el catálogo")
    void shouldDiscardSectionOutsideCatalog() {
        AcademicPeriod period = mock(AcademicPeriod.class);

        when(subjectRepository.findByCareerCodeAndPlanCodeAndCode(eq("036"), eq("2023"), eq("TA045")))
                .thenReturn(Optional.empty());

        int ingestedCount = service.parseAndIngestText(RAW_OFFER, period, "036", "2023");

        assertThat(ingestedCount).isZero();
        verify(sectionRepository, never()).save(any(SectionEntity.class));
        verify(scheduleRepository, never()).save(any(SectionScheduleEntity.class));
    }
}
