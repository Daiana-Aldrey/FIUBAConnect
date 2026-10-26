package ar.edu.uba.fiuba.connect.scheduler.infrastructure;

import ar.edu.uba.fiuba.connect.career.domain.Career;
import ar.edu.uba.fiuba.connect.career.infrastructure.CareerRepository;
import ar.edu.uba.fiuba.connect.department.domain.Department;
import ar.edu.uba.fiuba.connect.department.infrastructure.DepartmentRepository;
import ar.edu.uba.fiuba.connect.scheduler.application.service.OfferParserService;
import ar.edu.uba.fiuba.connect.scheduler.domain.AcademicPeriod;
import ar.edu.uba.fiuba.connect.scheduler.domain.Modality;
import ar.edu.uba.fiuba.connect.scheduler.domain.StudyPlan;
import ar.edu.uba.fiuba.connect.user.domain.Campus;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.Optional;
import org.springframework.core.io.ClassPathResource;

@Component
@Profile("dev")
@RequiredArgsConstructor
public class OfferTextRunner implements CommandLineRunner {

    private static final Logger LOGGER = LoggerFactory.getLogger(OfferTextRunner.class);
    private static final String OFFER_RESOURCE_PATH = "oferta.txt";

    private final OfferParserService offerParserService;
    private final AcademicPeriodRepository periodRepository;
    private final StudyPlanRepository planRepository;
    private final DepartmentRepository departmentRepository;
    private final CareerRepository careerRepository;

    @Value("${app.scheduler.default-campus:PASEO_COLON}")
    private Campus defaultCampus;

    @Value("${app.scheduler.default-modality:PRESENCIAL}")
    private Modality defaultModality;

    @Override
    public void run(String... args) {
        ClassPathResource offerResource = new ClassPathResource(OFFER_RESOURCE_PATH);
        if (!offerResource.exists()) {
            LOGGER.info("No se encontró {} en el classpath; se omite la ingesta.", OFFER_RESOURCE_PATH);
            return;
        }

        Optional<Career> career = careerRepository.findByCode("036");
        Optional<Department> department = departmentRepository.findById("75");
        if (career.isEmpty() || department.isEmpty()) {
            LOGGER.warn("Se omite la ingesta: faltan la carrera seed 036 o el departamento 75.");
            return;
        }

        AcademicPeriod period = periodRepository.findByYearAndSemester(2026, 2)
            .orElseGet(() -> periodRepository.save(new AcademicPeriod(
                2026, 2, LocalDate.of(2026, 8, 1), LocalDate.of(2026, 12, 31))));
        StudyPlan plan = planRepository.findByCareerAndCode(career.get(), "DEV-2026")
            .orElseGet(() -> planRepository.save(new StudyPlan(
                career.get(), "DEV-2026", "Plan demo 2026", true)));

        try (InputStream inputStream = offerResource.getInputStream()) {
            String rawText = new String(inputStream.readAllBytes(), StandardCharsets.UTF_8);
            int count = offerParserService.parseAndIngestText(
                    rawText, period, plan, department.get(), defaultCampus, defaultModality);
            if (count == 0) {
                LOGGER.info("La oferta ya estaba cargada o no contiene nuevas comisiones: {}.", OFFER_RESOURCE_PATH);
                return;
            }
            LOGGER.info("Oferta académica cargada desde {}: {} comisiones.", OFFER_RESOURCE_PATH, count);
        } catch (IOException exception) {
            LOGGER.error("No se pudo leer el archivo de oferta {}.", OFFER_RESOURCE_PATH, exception);
        }
    }
}