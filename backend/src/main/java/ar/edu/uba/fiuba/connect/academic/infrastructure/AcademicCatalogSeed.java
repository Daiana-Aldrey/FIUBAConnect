package ar.edu.uba.fiuba.connect.academic.infrastructure;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.CommandLineRunner;
import org.springframework.core.annotation.Order;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * Carga el catálogo del plan de estudios (materias y correlatividades) desde
 * un JSON del classpath. Es idempotente: solo siembra si el plan todavía no
 * tiene materias, de modo que se pueda corregir el catálogo sin tocar Flyway.
 *
 * @see academic_catalog_2023.json
 */
@Component
@Order(0)   // debe correr antes que OfferTextRunner (la oferta referencia el catálogo)
public class AcademicCatalogSeed implements CommandLineRunner {

    private static final Logger LOGGER = LoggerFactory.getLogger(AcademicCatalogSeed.class);

    private final JdbcTemplate db;
    private final ObjectMapper mapper = new ObjectMapper();

    public AcademicCatalogSeed(JdbcTemplate db) {
        this.db = db;
    }

    @Override
    public void run(String... args) throws Exception {
        JsonNode catalog = mapper.readTree(
                new ClassPathResource("academic_catalog_2023.json").getInputStream());

        String career = catalog.path("career_code").asText();
        String plan = catalog.path("plan_code").asText();

        Integer existing = db.queryForObject(
                "SELECT COUNT(*) FROM academic_subjects WHERE career_code = ? AND plan_code = ?",
                Integer.class, career, plan);
        if (existing != null && existing > 0) {
            return;
        }

        List<Object[]> subjects = new ArrayList<>();
        for (JsonNode item : catalog.path("subjects")) {
            subjects.add(new Object[]{
                    career, plan,
                    item.path("code").asText(),
                    item.path("name").asText(),
                    item.path("credits").asInt(),
                    item.path("total_hours").asInt(),
                    item.path("min_approved_credits").asInt(),
                    item.path("is_cbc").asBoolean(),
                    item.path("requires_cbc").asBoolean(),
                    item.path("category").asText(),
                    item.hasNonNull("plan_semester") ? item.path("plan_semester").asInt() : null
            });
        }

        db.batchUpdate("""
                INSERT INTO academic_subjects
                    (career_code, plan_code, code, name, credits, total_hours, min_approved_credits,
                     is_cbc, requires_cbc, category, plan_semester)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """, subjects);

        List<Object[]> prerequisites = new ArrayList<>();
        for (JsonNode item : catalog.path("prerequisites")) {
            prerequisites.add(new Object[]{
                    career, plan,
                    item.path("subject").asText(),
                    item.path("required").asText()
            });
        }

        db.batchUpdate("""
                INSERT INTO academic_prerequisites
                    (career_code, plan_code, subject_code, required_code)
                VALUES (?, ?, ?, ?)
                ON CONFLICT DO NOTHING
                """, prerequisites);

        LOGGER.info("Catálogo de la carrera {} plan {} cargado: {} materias, {} correlativas.",
                career, plan, subjects.size(), prerequisites.size());
    }
}
