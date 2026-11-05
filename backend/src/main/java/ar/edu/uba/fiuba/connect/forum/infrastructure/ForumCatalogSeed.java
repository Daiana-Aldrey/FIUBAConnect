package ar.edu.uba.fiuba.connect.forum.infrastructure;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.boot.CommandLineRunner;
import org.springframework.core.annotation.Order;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Crea un foro general por cada materia del plan de estudios, con su tema "General" y los temas
 * de {@code forum_topics_2023.json}, y las cátedras
 * (subforos) de cada materia a partir de los docentes de las comisiones de la oferta más reciente.
 * El catálogo y la oferta se siembran al arrancar (no con Flyway), por eso esto corre después de
 * {@code AcademicCatalogSeed} y {@code OfferTextRunner}. Es idempotente: no modifica lo existente.
 */
@Component
@Order(20)   // después de AcademicCatalogSeed (@Order(0)) y OfferTextRunner (@Order(10))
public class ForumCatalogSeed implements CommandLineRunner {

    static final String GENERAL_TOPIC = "General";
    static final String TOPICS_RESOURCE = "forum_topics_2023.json";

    /** Docentes de cada comisión del último período con oferta de cada materia que tiene foro. */
    private static final String LATEST_SECTION_PROFESSORS = """
            WITH ranked AS (
                SELECT a.code AS subject_code, cs.id AS section_id,
                       RANK() OVER (PARTITION BY a.code ORDER BY ap.year DESC, ap.semester DESC) AS period_rank
                FROM course_sections cs
                JOIN academic_subjects a ON a.id = cs.subject_id
                JOIN academic_periods ap ON ap.id = cs.academic_period_id
                JOIN forum_subjects fs ON fs.code = a.code
            )
            SELECT r.subject_code, r.section_id, sp.professor
            FROM ranked r JOIN section_professors sp ON sp.section_id = r.section_id
            WHERE r.period_rank = 1
            """;

    private final JdbcTemplate db;

    public ForumCatalogSeed(JdbcTemplate db) {
        this.db = db;
    }

    @Override
    public void run(String... args) {
        db.update("""
                INSERT INTO forum_subjects (code, name)
                SELECT DISTINCT ON (code) code, name FROM academic_subjects ORDER BY code
                ON CONFLICT (code) DO NOTHING
                """);
        db.update("""
                INSERT INTO forum_subject_codes (code, forum_subject_code)
                SELECT DISTINCT a.code, a.code FROM academic_subjects a
                JOIN forum_subjects fs ON fs.code = a.code
                ON CONFLICT (code) DO NOTHING
                """);
        db.update("""
                INSERT INTO topics (subject_code, name, position)
                SELECT fs.code, ?, 0 FROM forum_subjects fs
                ON CONFLICT (subject_code, name) DO NOTHING
                """, GENERAL_TOPIC);
        seedTopics();
        seedProfessorships();
    }

    /** Temas por materia, en el orden del archivo (después de "General"). Ignora materias sin foro. */
    private void seedTopics() {
        JsonNode topics;
        try (InputStream in = new ClassPathResource(TOPICS_RESOURCE).getInputStream()) {
            topics = new ObjectMapper().readTree(in).path("topics");
        } catch (IOException e) {
            throw new UncheckedIOException("No se pudo leer " + TOPICS_RESOURCE, e);
        }
        List<Object[]> rows = new ArrayList<>();
        topics.fields().forEachRemaining(entry -> {
            int position = 1;
            for (JsonNode name : entry.getValue()) {
                rows.add(new Object[]{entry.getKey(), name.asText(), position++, entry.getKey()});
            }
        });
        db.batchUpdate("""
                INSERT INTO topics (subject_code, name, position)
                SELECT ?, ?, ? WHERE EXISTS (SELECT 1 FROM forum_subjects WHERE code = ?)
                ON CONFLICT (subject_code, name) DO NOTHING
                """, rows);
    }

    private void seedProfessorships() {
        record Row(String subject, long section, String professor) {}
        List<Row> rows = db.query(LATEST_SECTION_PROFESSORS,
                (rs, n) -> new Row(rs.getString("subject_code"), rs.getLong("section_id"), rs.getString("professor")));

        // materia → comisión → docentes
        Map<String, Map<Long, List<String>>> bySubject = new TreeMap<>();
        for (Row row : rows) {
            bySubject.computeIfAbsent(row.subject(), k -> new TreeMap<>())
                    .computeIfAbsent(row.section(), k -> new ArrayList<>())
                    .add(row.professor());
        }

        bySubject.forEach((subject, sections) -> {
            // docente a cargo → docentes de todas sus comisiones
            Map<String, TreeSet<String>> professorships = new LinkedHashMap<>();
            sections.values().forEach(professors -> ProfessorshipNaming.leader(professors).ifPresent(leader ->
                    professorships.computeIfAbsent(leader, k -> new TreeSet<>())
                            .addAll(professors.stream().map(ProfessorshipNaming::withoutRole).toList())));

            Map<String, Long> surnameCount = professorships.keySet().stream()
                    .collect(Collectors.groupingBy(ProfessorshipNaming::name, Collectors.counting()));
            Function<String, String> nameOf = leader -> surnameCount.get(ProfessorshipNaming.name(leader)) > 1
                    ? ProfessorshipNaming.fullName(leader)
                    : ProfessorshipNaming.name(leader);

            // Cátedras ya cargadas (por migraciones o corridas anteriores): no se duplican ni se modifican.
            List<String> existing = db.queryForList("SELECT name FROM professorships WHERE subject_code = ?", String.class, subject);

            professorships.forEach((leader, professors) -> {
                String name = nameOf.apply(leader);
                if (existing.stream().anyMatch(e -> ProfessorshipNaming.sameProfessorship(name, e))) return;
                db.update("INSERT INTO professorships (subject_code, name) VALUES (?, ?) ON CONFLICT (subject_code, name) DO NOTHING",
                        subject, name);
                Long id = db.queryForObject("SELECT id FROM professorships WHERE subject_code = ? AND name = ?", Long.class, subject, name);
                for (String professor : professors) {
                    db.update("INSERT INTO professorship_professors (professorship_id, professor_name) VALUES (?, ?) ON CONFLICT DO NOTHING",
                            id, professor);
                }
            });
        });
    }
}
