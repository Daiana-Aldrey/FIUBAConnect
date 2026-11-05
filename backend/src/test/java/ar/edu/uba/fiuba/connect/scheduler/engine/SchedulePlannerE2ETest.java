package ar.edu.uba.fiuba.connect.scheduler.engine;

import ar.edu.uba.fiuba.connect.scheduler.application.service.OfferParserService;
import ar.edu.uba.fiuba.connect.scheduler.application.service.SchedulePlannerService;
import ar.edu.uba.fiuba.connect.scheduler.application.service.SectionOfferService;
import ar.edu.uba.fiuba.connect.scheduler.domain.AcademicPeriod;
import ar.edu.uba.fiuba.connect.scheduler.domain.PlanType;
import ar.edu.uba.fiuba.connect.scheduler.domain.SchedulePlan;
import ar.edu.uba.fiuba.connect.scheduler.domain.SchedulerPreferences;
import ar.edu.uba.fiuba.connect.scheduler.domain.Section;
import ar.edu.uba.fiuba.connect.scheduler.domain.TimeInterval;
import ar.edu.uba.fiuba.connect.scheduler.infrastructure.AcademicPeriodRepository;
import ar.edu.uba.fiuba.connect.scheduler.infrastructure.SectionRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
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
    private AcademicPeriodRepository periodRepository;

    @Autowired
    private SectionRepository sectionRepository;

    @Autowired
    private JdbcTemplate db;

    private static final String PLAN_CODE = "E2E-2020";

    private AcademicPeriod period;

    @BeforeEach
    void setUp() {
        // El plan de prueba y sus materias viven en academic_plans / academic_subjects
        // (la oferta solo referencia materias del catálogo).
        db.update("""
                INSERT INTO academic_plans (career_code, code, name)
                VALUES (?, ?, ?) ON CONFLICT DO NOTHING
                """, "036", PLAN_CODE, "Plan E2E 2020");
        db.update("""
                INSERT INTO academic_subjects (career_code, plan_code, code, name)
                VALUES (?, ?, ?, ?) ON CONFLICT DO NOTHING
                """, "036", PLAN_CODE, "TA045", "Taller de Programación");
        db.update("""
                INSERT INTO academic_subjects (career_code, plan_code, code, name)
                VALUES (?, ?, ?, ?) ON CONFLICT DO NOTHING
                """, "036", PLAN_CODE, "TA046", "Análisis de la Información");
        period = periodRepository.save(new AcademicPeriod(
            2026, 1, LocalDate.of(2026, 1, 1), LocalDate.of(2026, 6, 30)));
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

        int ingestedSections = offerParserService.parseAndIngestText(
                rawPdfText, period, "036", PLAN_CODE);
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