package ar.edu.uba.fiuba.connect.scheduler.infrastructure;

import ar.edu.uba.fiuba.connect.scheduler.application.service.OfferParserService;
import ar.edu.uba.fiuba.connect.scheduler.domain.AcademicPeriod;
import ar.edu.uba.fiuba.connect.scheduler.domain.Modality;
import ar.edu.uba.fiuba.connect.user.domain.Campus;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.core.annotation.Order;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import org.springframework.core.io.ClassPathResource;

/**
 * Ingresa la oferta del cuatrimestre (oferta.txt) como comisiones de las
 * materias del catálogo. No crea materias ni planes: esas filas las siembra
 * AcademicCatalogSeed y solo se referencian por código.
 */
@Component
// @Profile("dev")  // comentado para probar en producción
@Order(10)  // después de AcademicCatalogSeed: la oferta solo adjunta comisiones al catálogo
@RequiredArgsConstructor
public class OfferTextRunner implements CommandLineRunner {

    private static final Logger LOGGER = LoggerFactory.getLogger(OfferTextRunner.class);
    private static final String OFFER_RESOURCE_PATH = "oferta.txt";
    private static final String CAREER_CODE = "036";
    private static final String PLAN_CODE = "2023";

    private final OfferParserService offerParserService;
    private final AcademicPeriodRepository periodRepository;
    private final JdbcTemplate db;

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

        Integer planExists = db.queryForObject("""
                SELECT COUNT(*) FROM academic_plans
                WHERE career_code = ? AND code = ?
                """, Integer.class, CAREER_CODE, PLAN_CODE);
        if (planExists == null || planExists == 0) {
            LOGGER.warn("Se omite la ingesta: no existe el plan {} / {}.", CAREER_CODE, PLAN_CODE);
            return;
        }

        AcademicPeriod period = periodRepository.findByYearAndSemester(2026, 2)
            .orElseGet(() -> periodRepository.save(new AcademicPeriod(
                2026, 2, LocalDate.of(2026, 8, 1), LocalDate.of(2026, 12, 31))));

        try (InputStream inputStream = offerResource.getInputStream()) {
            String rawText = new String(inputStream.readAllBytes(), StandardCharsets.UTF_8);
            int count = offerParserService.parseAndIngestText(
                    rawText, period, CAREER_CODE, PLAN_CODE, defaultCampus, defaultModality);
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
