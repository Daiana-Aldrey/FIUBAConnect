package ar.edu.uba.fiuba.connect.forum;

import ar.edu.uba.fiuba.connect.forum.infrastructure.ForumCatalogSeed;
import ar.edu.uba.fiuba.connect.forum.infrastructure.ForumDemoSeed;
import org.springframework.transaction.support.TransactionTemplate;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oidcLogin;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@Testcontainers
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class ForumSubjectCatalogIntegrationTest {
    @Container static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:17-alpine");
    @DynamicPropertySource static void database(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", postgres::getJdbcUrl);
        registry.add("spring.datasource.username", postgres::getUsername);
        registry.add("spring.datasource.password", postgres::getPassword);
    }
    @Autowired JdbcTemplate db;
    @Autowired MockMvc mvc;
    @Autowired ForumCatalogSeed seed;
    @Autowired TransactionTemplate transaction;

    @Test void everyPlanSubjectHasAGeneralForumWithGeneralTopic() {
        Integer missing = db.queryForObject("""
                SELECT COUNT(DISTINCT a.code) FROM academic_subjects a
                WHERE NOT EXISTS (SELECT 1 FROM forum_subjects fs JOIN forum_subject_codes fsc ON fsc.forum_subject_code = fs.code
                                  WHERE fs.code = a.code AND fsc.code = a.code)
                   OR NOT EXISTS (SELECT 1 FROM topics t WHERE t.subject_code = a.code AND t.name = 'General')
                """, Integer.class);
        assertThat(db.queryForObject("SELECT COUNT(*) FROM academic_subjects", Integer.class)).isPositive();
        assertThat(missing).isZero();
    }

    @Test void seedIsIdempotent() {
        int before = db.queryForObject("SELECT COUNT(*) FROM forum_subjects", Integer.class);
        int topicsBefore = db.queryForObject("SELECT COUNT(*) FROM topics", Integer.class);
        seed.run();
        assertThat(db.queryForObject("SELECT COUNT(*) FROM forum_subjects", Integer.class)).isEqualTo(before);
        assertThat(db.queryForObject("SELECT COUNT(*) FROM topics", Integer.class)).isEqualTo(topicsBefore);
    }

    @Test void separatesSubjectsInProgressAndCountsProfessorshipsAndPosts() throws Exception {
        long user = db.queryForObject("INSERT INTO users (google_id, onboarding_completed) VALUES ('cat-user', true) RETURNING id", Long.class);
        String code = db.queryForObject("SELECT code FROM academic_subjects ORDER BY code LIMIT 1", String.class);
        String career = db.queryForObject("SELECT career_code FROM academic_subjects WHERE code = ? LIMIT 1", String.class, code);
        String plan = db.queryForObject("SELECT plan_code FROM academic_subjects WHERE code = ? LIMIT 1", String.class, code);
        db.update("INSERT INTO academic_subject_courses (user_id, career_code, plan_code, subject_code, state) VALUES (?, ?, ?, ?, 'IN_PROGRESS')", user, career, plan, code);
        long prof = db.queryForObject("INSERT INTO professorships (subject_code, name) VALUES (?, 'Cátedra X') RETURNING id", Long.class, code);
        long topic = db.queryForObject("SELECT id FROM topics WHERE subject_code = ? AND name = 'General'", Long.class, code);
        db.update("INSERT INTO posts (author_id, type, subject_code, professorship_id, topic_id, title, body) VALUES (?, 'QUESTION', ?, ?, ?, 'T', 'B')", user, code, prof, topic);

        mvc.perform(get("/forums/subject-forums").with(login()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.mine.length()").value(1))
            .andExpect(jsonPath("$.mine[0].code").value(code))
            .andExpect(jsonPath("$.mine[0].academic_state").value("IN_PROGRESS"))
            .andExpect(jsonPath("$.mine[0].professorships.length()").value(1))
            .andExpect(jsonPath("$.mine[0].professorships[0].name").value("Cátedra X"))
            .andExpect(jsonPath("$.mine[0].posts_count").value(1))
            .andExpect(jsonPath("$.others[*].code").value(not(hasItem(code))));
        mvc.perform(get("/forums/subject-forums/{code}", code).with(login()))
            .andExpect(jsonPath("$.code").value(code))
            .andExpect(jsonPath("$.posts_count").value(1));
        mvc.perform(get("/forums/subjects/{code}/professorships", code).with(login()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.length()").value(1))
            .andExpect(jsonPath("$[0].name").value("Cátedra X"))
            .andExpect(jsonPath("$[0].posts_count").value(1));

        // Final pendiente con historial de recursada: aparece una sola vez.
        db.update("INSERT INTO academic_subject_retakes (user_id, career_code, plan_code, subject_code) VALUES (?, ?, ?, ?)",
                user, career, plan, code);
        db.update("UPDATE academic_subject_courses SET state = 'COMPLETED' WHERE user_id = ?",
                user);

        mvc.perform(get("/forums/subject-forums").with(login()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.mine.length()").value(1))
            .andExpect(jsonPath("$.mine[0].code").value(code))
            .andExpect(jsonPath("$.mine[0].academic_state").value("COMPLETED"))
            .andExpect(jsonPath("$.others[*].code").value(not(hasItem(code))));

        // Sin cursada actual, la recursada sigue destacada.
        db.update("DELETE FROM academic_subject_courses WHERE user_id = ?", user);

        mvc.perform(get("/forums/subject-forums").with(login()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.mine.length()").value(1))
            .andExpect(jsonPath("$.mine[0].code").value(code))
            .andExpect(jsonPath("$.mine[0].academic_state").value("RETAKEN"))
            .andExpect(jsonPath("$.others[*].code").value(not(hasItem(code))));

        // Al aprobarla, el historial no debe mantenerla destacada.
        db.update("INSERT INTO academic_approved_subjects (user_id, career_code, plan_code, subject_code) VALUES (?, ?, ?, ?)",
                user, career, plan, code);

        mvc.perform(get("/forums/subject-forums").with(login()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.mine.length()").value(0))
            .andExpect(jsonPath("$.others[*].code").value(hasItem(code)));
    }

    @Test void createsProfessorshipsFromLatestOfferWithoutDuplicatingExistingOnes() {
        String code = db.queryForObject("SELECT code FROM academic_subjects ORDER BY code LIMIT 1", String.class);
        long subjectId = db.queryForObject("SELECT id FROM academic_subjects WHERE code = ? LIMIT 1", Long.class, code);
        long old = period(2090, 1);
        long latest = period(2090, 2);
        section(subjectId, old, "99", "Antiguo Pedro (Profesor/a Titular/a)");
        section(subjectId, latest, "04A", "Zitto Miguel Eduardo (Profesor/a Adjunto/a)", "Bibiloni Fernando (Ayudante 2do/a)");
        section(subjectId, latest, "04B", "Zitto Miguel Eduardo (Profesor/a Adjunto/a)", "Durante Flavio Anibal (Ayudante 1ro/a)");
        section(subjectId, latest, "01", "Lopez Claudia Andrea (Profesor/a Adjunto/a)");
        section(subjectId, latest, "02", "Solo Ayudante (Ayudante 1ro/a)");
        db.update("INSERT INTO professorships (subject_code, name) VALUES (?, 'Cátedra López Andrea')", code);

        seed.run();
        seed.run();

        assertThat(db.queryForList("SELECT name FROM professorships WHERE subject_code = ? ORDER BY name", String.class, code))
            .containsExactly("Cátedra López Andrea", "Cátedra Zitto");
        assertThat(db.queryForList("""
                SELECT pp.professor_name FROM professorship_professors pp JOIN professorships p ON p.id = pp.professorship_id
                WHERE p.subject_code = ? AND p.name = 'Cátedra Zitto' ORDER BY 1""", String.class, code))
            .containsExactly("Bibiloni Fernando", "Durante Flavio Anibal", "Zitto Miguel Eduardo");
    }

    @Test void reportsCategoryOfEachSubjectInThePlan() throws Exception {
        db.update("INSERT INTO users (google_id, onboarding_completed) VALUES ('cat-user', true)");
        String cbc = db.queryForObject("SELECT code FROM academic_subjects WHERE is_cbc LIMIT 1", String.class);
        String elective = db.queryForObject("SELECT code FROM academic_subjects WHERE category = 'Materias Electivas' LIMIT 1", String.class);
        String mandatory = db.queryForObject("SELECT code FROM academic_subjects WHERE category = 'Materias Obligatorias' LIMIT 1", String.class);
        db.update("INSERT INTO forum_subjects (code, name) VALUES ('CAT-FREE', 'Fuera del plan')");
        mvc.perform(get("/forums/subject-forums/{code}", cbc).with(login())).andExpect(jsonPath("$.category").value("CBC"));
        mvc.perform(get("/forums/subject-forums/{code}", elective).with(login())).andExpect(jsonPath("$.category").value("ELECTIVA"));
        mvc.perform(get("/forums/subject-forums/{code}", mandatory).with(login())).andExpect(jsonPath("$.category").value("OBLIGATORIA"));
        mvc.perform(get("/forums/subject-forums/{code}", "CAT-FREE").with(login())).andExpect(jsonPath("$.category").value("OTRA"));
    }

    @Test void loadsTopicsOfEachPlanSubjectAfterGeneral() {
        assertThat(db.queryForList("SELECT name FROM topics WHERE subject_code = 'CB100' ORDER BY position, name", String.class))
            .startsWith("General")
            .containsSubsequence("Complejidad algorítmica", "Recursión", "Grafos");
        Integer subjectsWithOnlyGeneral = db.queryForObject("""
                SELECT COUNT(*) FROM forum_subjects fs
                WHERE NOT EXISTS (SELECT 1 FROM topics t WHERE t.subject_code = fs.code AND t.name <> 'General')""", Integer.class);
        assertThat(subjectsWithOnlyGeneral).isZero();
    }

    @Test void demoDataLoadsOnceUsingRealProfessorshipsAndTopics() {
        db.update("INSERT INTO professorships (subject_code, name) VALUES ('TA044', 'Cátedra Merlino') "
                + "ON CONFLICT (subject_code, name) DO NOTHING");
        ForumDemoSeed demo = new ForumDemoSeed(db, transaction);
        demo.run();
        demo.run();
        assertThat(db.queryForObject("""
                SELECT t.name FROM posts p JOIN topics t ON t.id = p.topic_id JOIN professorships pr ON pr.id = p.professorship_id
                WHERE p.title = '¿Cuándo usar LEFT JOIN en vez de INNER JOIN?'""", String.class)).isEqualTo("SQL");
        assertThat(db.queryForObject("SELECT COUNT(*) FROM posts WHERE title = '¿Cuándo usar LEFT JOIN en vez de INNER JOIN?'", Integer.class)).isEqualTo(1);
        assertThat(db.queryForObject("SELECT COUNT(*) FROM posts WHERE type = 'COMMENT'", Integer.class)).isPositive();
    }

    @Test void unknownSubjectIsNotFound() throws Exception {
        db.update("INSERT INTO users (google_id, onboarding_completed) VALUES ('cat-user', true)");
        mvc.perform(get("/forums/subject-forums/{code}", "NOPE").with(login())).andExpect(status().isNotFound());
    }

    @Test void requiresSession() throws Exception {
        mvc.perform(get("/forums/subject-forums")).andExpect(status().isUnauthorized());
    }

    @Test void specificProfessorshipExcludesGeneralMaterialsWhileGeneralForumIncludesThem() throws Exception {
        long user = db.queryForObject("INSERT INTO users (google_id, onboarding_completed) VALUES ('cat-user2', true) RETURNING id", Long.class);
        String code = db.queryForObject("SELECT code FROM academic_subjects ORDER BY code LIMIT 1", String.class);
        long prof = db.queryForObject("INSERT INTO professorships (subject_code, name) VALUES (?, 'Cátedra P') RETURNING id", Long.class, code);
        long generalForum = db.queryForObject("INSERT INTO professorships (subject_code, name) VALUES (?, 'Foro General · Prueba') RETURNING id", Long.class, code);
        long topic = db.queryForObject("SELECT id FROM topics WHERE subject_code = ? AND name = 'General'", Long.class, code);
        long general = db.queryForObject("INSERT INTO posts (author_id, type, subject_code, topic_id, title, body, material_kind, created_at) VALUES (?, 'MATERIAL', ?, ?, 'Material General', 'Desc', 'RESUMEN', now()) RETURNING id", Long.class, user, code, topic);
        long profPost = db.queryForObject("INSERT INTO posts (author_id, type, subject_code, professorship_id, topic_id, title, body, created_at) VALUES (?, 'QUESTION', ?, ?, ?, 'Consulta Cátedra', 'Desc', now() - interval '1 day') RETURNING id", Long.class, user, code, prof, topic);

        mvc.perform(get("/forums/posts")
                .param("subject_code", code)
                .param("professorship_id", String.valueOf(prof))
                .param("sort", "RELEVANCE")
                .with(oidcLogin().idToken(t -> t.subject("cat-user2"))))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.items.length()").value(1))
            .andExpect(jsonPath("$.items[0].id").value(profPost));

        mvc.perform(get("/forums/posts")
                .param("subject_code", code)
                .param("professorship_id", String.valueOf(generalForum))
                .param("sort", "RELEVANCE")
                .with(oidcLogin().idToken(t -> t.subject("cat-user2"))))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.items.length()").value(1))
            .andExpect(jsonPath("$.items[0].id").value(general));
    }

    private long period(int year, int semester) {
        return db.queryForObject("INSERT INTO academic_periods (year, semester, start_date, end_date) VALUES (?, ?, make_date(?, 3, 1), make_date(?, 7, 1)) RETURNING id",
            Long.class, year, semester, year, year);
    }

    private void section(long subjectId, long period, String courseCode, String... professors) {
        long id = db.queryForObject("INSERT INTO course_sections (subject_id, academic_period_id, course_code, campus, modality) VALUES (?, ?, ?, 'PASEO_COLON', 'PRESENCIAL') RETURNING id",
            Long.class, subjectId, period, courseCode);
        for (String professor : professors) db.update("INSERT INTO section_professors (section_id, professor) VALUES (?, ?)", id, professor);
    }

    private RequestPostProcessor login() {
        return oidcLogin().idToken(token -> token.subject("cat-user"));
    }
}
