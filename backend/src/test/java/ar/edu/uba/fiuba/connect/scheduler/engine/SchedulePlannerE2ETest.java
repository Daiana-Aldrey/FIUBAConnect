package ar.edu.uba.fiuba.connect.scheduler.engine;

import ar.edu.uba.fiuba.connect.department.domain.Department;
import ar.edu.uba.fiuba.connect.department.infrastructure.DepartmentRepository;
import ar.edu.uba.fiuba.connect.career.domain.Career;
import ar.edu.uba.fiuba.connect.career.infrastructure.CareerRepository;
import ar.edu.uba.fiuba.connect.scheduler.application.service.OfferParserService;
import ar.edu.uba.fiuba.connect.scheduler.application.service.SchedulePlannerService;
import ar.edu.uba.fiuba.connect.scheduler.application.service.SectionOfferService;
import ar.edu.uba.fiuba.connect.scheduler.domain.AcademicPeriod;
import ar.edu.uba.fiuba.connect.scheduler.domain.PlanType;
import ar.edu.uba.fiuba.connect.scheduler.domain.SchedulePlan;
import ar.edu.uba.fiuba.connect.scheduler.domain.SchedulerPreferences;
import ar.edu.uba.fiuba.connect.scheduler.domain.Section;
import ar.edu.uba.fiuba.connect.scheduler.domain.StudyPlan;
import ar.edu.uba.fiuba.connect.scheduler.domain.TimeInterval;
import ar.edu.uba.fiuba.connect.scheduler.infrastructure.AcademicPeriodRepository;
import ar.edu.uba.fiuba.connect.scheduler.infrastructure.SectionRepository;
import ar.edu.uba.fiuba.connect.scheduler.infrastructure.StudyPlanRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(properties = {
    "spring.security.oauth2.client.registration.google.client-id=test-client-id",
    "spring.security.oauth2.client.registration.google.client-secret=test-client-secret"
})
@Transactional
class SchedulePlannerE2ETest {

    @Autowired
    private OfferParserService offerParserService;

    @Autowired
    private SectionOfferService sectionOfferService;

    @Autowired
    private SchedulePlannerService schedulePlannerService;

    @Autowired
    private CareerRepository careerRepository;

    @Autowired
    private StudyPlanRepository studyPlanRepository;

    @Autowired
    private AcademicPeriodRepository periodRepository;

    @Autowired
    private DepartmentRepository departmentRepository;

    @Autowired
    private SectionRepository sectionRepository;

    private StudyPlan plan;
    private AcademicPeriod period;
    private Department department;

    @BeforeEach
    void setUp() {
        Career career = careerRepository.findByCode("036").orElseThrow();
        plan = studyPlanRepository.save(new StudyPlan(career, "E2E-2020", "Plan E2E 2020", true));
        period = periodRepository.save(new AcademicPeriod(
            2026, 1, LocalDate.of(2026, 1, 1), LocalDate.of(2026, 6, 30)));
        department = departmentRepository.save(new Department("99", "Departamento E2E"));
    }

    @Test
    void shouldParseIngestAndResolveValidSchedules() {
        String rawPdfText = """
            TA045 Taller de Programación
            Comisión Curso 01 - M. Mendez
            Cupo: 30
                Sede: PASEO_COLON
                Modalidad: PRESENCIAL
            Miércoles 19:00-22:00 (Teórica)
            Viernes 19:00-22:00 (Práctica)

            TA046 Análisis de la Información
            Comisión Curso 02 - A. Silva
            Cupo: 25
                Sede: LAS_HERAS
                Modalidad: VIRTUAL
            Lunes 19:00-22:00 (Teórica)
            Miércoles 19:00-22:00 (Práctica)
                """;

        int ingestedSections = offerParserService.parseAndIngestText(rawPdfText, period, plan, department);
        assertThat(ingestedSections).isGreaterThan(0);
        assertThat(sectionRepository.findAll()).isNotEmpty();

        List<Section> sections = sectionOfferService.findAll().stream()
            .filter(offer -> (offer.subjectCode().equals("TA045") && offer.professor().equals("Curso 01"))
                || (offer.subjectCode().equals("TA046") && offer.professor().equals("Curso 02")))
            .map(offer -> new Section(
                offer.id(),
                offer.subjectCode(),
                offer.professor(),
                offer.campus(),
                offer.modality(),
                offer.schedules().stream()
                    .map(s -> new TimeInterval(
                        s.day(),
                        Integer.parseInt(s.startTime().replace(":", "")),
                        Integer.parseInt(s.endTime().replace(":", ""))
                    ))
                    .toList()
            ))
            .toList();

        // Como TA045 (Curso 01) y TA046 (Curso 02) se pisan los miércoles 19:00-22:00,
        // al pedir 2 materias no debe haber planes válidos, y al pedir 1 materia debe haber 2 planes.
        SchedulerPreferences twoSubjectsPrefs = new SchedulerPreferences(
            List.of(), null, null, Map.of(), PlanType.EQUILIBRADO, 2, null
        );
        assertThat(schedulePlannerService.generatePlans(sections, twoSubjectsPrefs)).isEmpty();

        SchedulerPreferences oneSubjectPrefs = new SchedulerPreferences(
            List.of(), null, null, Map.of(), PlanType.EQUILIBRADO, 1, null
        );
        List<SchedulePlan> generatedPlans = schedulePlannerService.generatePlans(sections, oneSubjectPrefs);
        assertThat(generatedPlans).hasSize(2);
    }
}