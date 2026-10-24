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
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.Optional;

@Component
@Profile("dev")
@RequiredArgsConstructor
public class OfferTextRunner implements CommandLineRunner {

    private static final Logger LOGGER = LoggerFactory.getLogger(OfferTextRunner.class);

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
        Path textFile = findTextFile();
        if (textFile == null) {
            LOGGER.info("No se encontró src/main/resources/oferta.txt; se omite la ingesta.");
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

        try {
            String rawText = Files.readString(textFile, StandardCharsets.UTF_8);
            int count = offerParserService.parseAndIngestText(
                    rawText, period, plan, department.get(), defaultCampus, defaultModality);
            if (count == 0) {
                LOGGER.info("La oferta ya estaba cargada o no contiene nuevas comisiones: {}.", textFile);
                return;
            }
            LOGGER.info("Oferta académica cargada desde {}: {} comisiones.", textFile, count);
        } catch (IOException exception) {
            LOGGER.error("No se pudo leer el archivo de oferta {}.", textFile, exception);
        }
    }

    private Path findTextFile() {
        Path fromWorkspaceRoot = Path.of("src/main/resources/oferta.txt");
        if (Files.isRegularFile(fromWorkspaceRoot)) {
            return fromWorkspaceRoot;
        }

        Path fromBackendDirectory = Path.of("../src/main/resources/oferta.txt");
        return Files.isRegularFile(fromBackendDirectory) ? fromBackendDirectory : null;
    }
}