package ar.edu.uba.fiuba.connect.academic.application;

import ar.edu.uba.fiuba.connect.user.domain.User;
import ar.edu.uba.fiuba.connect.user.infrastructure.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oidcLogin;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@Testcontainers
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class AcademicStatusIntegrationTest {

    @Container
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:17-alpine")
            .withDatabaseName("fiuba_connect_test")
            .withUsername("fiuba_connect")
            .withPassword("fiuba_connect");

    @DynamicPropertySource
    static void databaseProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", postgres::getJdbcUrl);
        registry.add("spring.datasource.username", postgres::getUsername);
        registry.add("spring.datasource.password", postgres::getPassword);
    }

    @Autowired UserRepository users;
    @Autowired JdbcTemplate db;
    @Autowired AcademicStatusService service;
    @Autowired AcademicProgressService progressService;
    @Autowired MockMvc mvc;

    @Test
    void rechazaAnonimo() throws Exception {
        mvc.perform(get("/academic/status"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @Transactional
    void respondeAutenticado() throws Exception {
        var user = User.register("user", "http-test@fi.uba.ar",
                "Prueba", "HTTP");
        user.getPersonalData().update(
                "Prueba", "HTTP", "036", null, null);
        users.saveAndFlush(user);

        mvc.perform(get("/academic/status").with(oidcLogin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.careerCode").value("036"))
                .andExpect(jsonPath("$.catalogAvailable").value(false));
    }

    @Test
    @Transactional
    void aislaAprobadas() {
        var first = User.register("student-one", "one@fi.uba.ar", "Uno", "Prueba");
        first.getPersonalData().update("Uno", "Prueba", "036", null, null);
        first = users.saveAndFlush(first);

        var second = User.register("student-two", "two@fi.uba.ar", "Dos", "Prueba");
        second.getPersonalData().update("Dos", "Prueba", "036", null, null);
        users.saveAndFlush(second);

        prepararPlan(first.getId(), second.getId());

        db.update("INSERT INTO academic_subjects (career_code, plan_code, code, name) VALUES (?, ?, ?, ?)",
                "036", "test-plan", "T01", "Materia inicial");
        db.update("INSERT INTO academic_subjects (career_code, plan_code, code, name) VALUES (?, ?, ?, ?)",
                "036", "test-plan", "T02", "Materia avanzada");
        db.update("INSERT INTO academic_prerequisites (career_code, plan_code, subject_code, required_code) VALUES (?, ?, ?, ?)",
                "036", "test-plan", "T02", "T01");
        db.update("INSERT INTO academic_approved_subjects (user_id, career_code, plan_code, subject_code) VALUES (?, ?, ?, ?)",
                first.getId(), "036", "test-plan", "T01");

        var one = service.getStatus("student-one");
        var two = service.getStatus("student-two");

        assertEquals(1, one.approvedCount());
        assertEquals(0, two.approvedCount());

        assertTrue(one.subjects().stream()
                .filter(s -> s.code().equals("T02"))
                .findFirst().orElseThrow().eligible());

        assertFalse(two.subjects().stream()
                .filter(s -> s.code().equals("T02"))
                .findFirst().orElseThrow().eligible());
    }

    @Test
    @Transactional
    void clasificaMaterias() {
        var user = User.register("test-academic-google",
                "academic-test@fi.uba.ar", "Prueba", "Integracion");
        user.getPersonalData().update("Prueba", "Integracion", "036", null, null);
        user = users.saveAndFlush(user);

        prepararPlan(user.getId());

        db.update("INSERT INTO academic_subjects (career_code, plan_code, code, name) VALUES (?, ?, ?, ?)",
                "036", "test-plan", "T01", "Materia inicial");
        db.update("INSERT INTO academic_subjects (career_code, plan_code, code, name) VALUES (?, ?, ?, ?)",
                "036", "test-plan", "T02", "Materia intermedia");
        db.update("INSERT INTO academic_subjects (career_code, plan_code, code, name) VALUES (?, ?, ?, ?)",
                "036", "test-plan", "T03", "Materia avanzada");

        db.update("INSERT INTO academic_prerequisites (career_code, plan_code, subject_code, required_code) VALUES (?, ?, ?, ?)",
                "036", "test-plan", "T02", "T01");
        db.update("INSERT INTO academic_prerequisites (career_code, plan_code, subject_code, required_code) VALUES (?, ?, ?, ?)",
                "036", "test-plan", "T03", "T02");

        db.update("INSERT INTO academic_approved_subjects (user_id, career_code, plan_code, subject_code) VALUES (?, ?, ?, ?)",
                user.getId(), "036", "test-plan", "T01");

        var result = service.getStatus("test-academic-google");

        assertEquals("036", result.careerCode());
        assertTrue(result.catalogAvailable());
        assertEquals(1, result.approvedCount());
        assertEquals(1, result.availableCount());
        assertEquals(3, result.subjects().size());

        var approved = result.subjects().stream()
                .filter(s -> s.code().equals("T01")).findFirst().orElseThrow();
        var available = result.subjects().stream()
                .filter(s -> s.code().equals("T02")).findFirst().orElseThrow();
        var blocked = result.subjects().stream()
                .filter(s -> s.code().equals("T03")).findFirst().orElseThrow();

        assertTrue(approved.approved());
        assertTrue(available.eligible());
        assertTrue(available.prerequisites().get(0).approved());
        assertFalse(blocked.eligible());
        assertFalse(blocked.prerequisites().get(0).approved());
    }

    private void prepararPlan(Long... userIds) {
        db.update("""
                INSERT INTO academic_plans (career_code, code, name)
                VALUES (?, ?, ?)
                """, "036", "test-plan", "Plan de prueba");

        db.update("""
                INSERT INTO academic_catalog_reviews
                    (career_code, plan_code, verified)
                VALUES (?, ?, ?)
                """, "036", "test-plan", true);

        for (Long userId : userIds) {
            db.update("""
                    INSERT INTO academic_profiles
                        (user_id, career_code, plan_code, history_loaded)
                    VALUES (?, ?, ?, ?)
                    """, userId, "036", "test-plan", true);
        }
    }

    @Test
    @Transactional
    void guardaProgreso() {
        var student = User.register("progress-one", "progress-one@fi.uba.ar",
                "Prueba", "Progreso");
        student.getPersonalData().update("Prueba", "Progreso", "036", null, null);
        student = users.saveAndFlush(student);

        prepararPlan(student.getId());

        db.update("""
                INSERT INTO academic_subjects
                    (career_code, plan_code, code, name)
                VALUES (?, ?, ?, ?)
                """, "036", "test-plan", "T01", "Materia inicial");

        progressService.updateProgress("progress-one",
                new AcademicProgressUpdate("test-plan", java.util.List.of(
                        new AcademicProgressUpdate.Approved(
                                "T01", 8, java.time.LocalDate.of(2026, 10, 1)))));

        var saved = progressService.getProgress("progress-one");

        assertTrue(saved.historyLoaded());
        assertEquals("test-plan", saved.planCode());
        assertEquals(1, saved.approvedSubjects().size());
        assertEquals(8, saved.approvedSubjects().get(0).grade());
        assertEquals(java.time.LocalDate.of(2026, 10, 1),
                saved.approvedSubjects().get(0).approvedOn());
        assertEquals(1, service.getStatus("progress-one").approvedCount());

        progressService.updateProgress("progress-one",
                new AcademicProgressUpdate("test-plan", java.util.List.of()));

        var empty = progressService.getProgress("progress-one");

        assertTrue(empty.historyLoaded());
        assertTrue(empty.approvedSubjects().isEmpty());
        assertEquals(0, service.getStatus("progress-one").approvedCount());
    }

    @Test
    @Transactional
    void rechazaMaterias() {
        var student = User.register("progress-invalid", "progress-invalid@fi.uba.ar",
                "Prueba", "Validacion");
        student.getPersonalData().update("Prueba", "Validacion", "036", null, null);
        student = users.saveAndFlush(student);

        prepararPlan(student.getId());

        db.update("""
                INSERT INTO academic_subjects
                    (career_code, plan_code, code, name)
                VALUES (?, ?, ?, ?)
                """, "036", "test-plan", "T01", "Materia inicial");

        progressService.updateProgress("progress-invalid",
                new AcademicProgressUpdate("test-plan", java.util.List.of(
                        new AcademicProgressUpdate.Approved("T01", 9, null))));

        assertThrows(org.springframework.web.server.ResponseStatusException.class,
                () -> progressService.updateProgress("progress-invalid",
                        new AcademicProgressUpdate("test-plan", java.util.List.of(
                                new AcademicProgressUpdate.Approved("T99", 8, null)))));

        assertThrows(org.springframework.web.server.ResponseStatusException.class,
                () -> progressService.updateProgress("progress-invalid",
                        new AcademicProgressUpdate("test-plan", java.util.List.of(
                                new AcademicProgressUpdate.Approved("T01", 3, null)))));

        assertThrows(org.springframework.web.server.ResponseStatusException.class,
                () -> progressService.updateProgress("progress-invalid",
                        new AcademicProgressUpdate("test-plan", java.util.List.of(
                                new AcademicProgressUpdate.Approved("T01", 8, null),
                                new AcademicProgressUpdate.Approved("T01", 9, null)))));

        var saved = progressService.getProgress("progress-invalid");

        assertEquals(1, saved.approvedSubjects().size());
        assertEquals(9, saved.approvedSubjects().get(0).grade());
    }

    @Test
    @Transactional
    void aislaHistoriales() {
        var first = User.register("progress-a", "progress-a@fi.uba.ar",
                "Primero", "Prueba");
        first.getPersonalData().update("Primero", "Prueba", "036", null, null);
        first = users.saveAndFlush(first);

        var second = User.register("progress-b", "progress-b@fi.uba.ar",
                "Segundo", "Prueba");
        second.getPersonalData().update("Segundo", "Prueba", "036", null, null);
        users.saveAndFlush(second);

        prepararPlan(first.getId());

        db.update("""
                INSERT INTO academic_subjects
                    (career_code, plan_code, code, name)
                VALUES (?, ?, ?, ?)
                """, "036", "test-plan", "T01", "Materia inicial");

        progressService.updateProgress("progress-a",
                new AcademicProgressUpdate("test-plan", java.util.List.of(
                        new AcademicProgressUpdate.Approved("T01", 8, null))));

        assertEquals(1, progressService.getProgress("progress-a")
                .approvedSubjects().size());

        var other = progressService.getProgress("progress-b");

        assertFalse(other.historyLoaded());
        assertTrue(other.approvedSubjects().isEmpty());
    }


    @Test
    @Transactional
    void rechazaPlanProvisorio() {
        var student = User.register("invalid-plan", "invalid-plan@fi.uba.ar",
                "Prueba", "Plan");
        student.getPersonalData().update("Prueba", "Plan", "036", null, null);
        users.saveAndFlush(student);

        var error = assertThrows(
                org.springframework.web.server.ResponseStatusException.class,
                () -> progressService.updateProgress("invalid-plan",
                        new AcademicProgressUpdate("unassigned", java.util.List.of())));

        assertEquals(org.springframework.http.HttpStatus.BAD_REQUEST, error.getStatusCode());
        assertFalse(progressService.getProgress("invalid-plan").historyLoaded());
    }

    @Test
    @Transactional
    void permiteHistorialVacio() {
        var student = User.register("empty-plan", "empty-plan@fi.uba.ar",
                "Prueba", "Plan");
        student.getPersonalData().update("Prueba", "Plan", "036", null, null);
        users.saveAndFlush(student);

        progressService.updateProgress("empty-plan",
                new AcademicProgressUpdate("1986", java.util.List.of()));

        var result = progressService.getProgress("empty-plan");

        assertEquals("1986", result.planCode());
        assertTrue(result.historyLoaded());
        assertTrue(result.approvedSubjects().isEmpty());
        assertFalse(service.getStatus("empty-plan").catalogAvailable());
    }


    @Test
    @Transactional
    void conservaOtroPlan() {
        var student = User.register("plan-switch", "plan-switch@fi.uba.ar",
                "Prueba", "Cambio");
        student.getPersonalData().update("Prueba", "Cambio", "036", null, null);
        student = users.saveAndFlush(student);

        prepararPlan(student.getId());

        db.update("""
                INSERT INTO academic_subjects
                    (career_code, plan_code, code, name)
                VALUES (?, ?, ?, ?)
                """, "036", "test-plan", "T01", "Materia inicial");

        progressService.updateProgress("plan-switch",
                new AcademicProgressUpdate("test-plan", java.util.List.of(
                        new AcademicProgressUpdate.Approved("T01", 8, null))));

        progressService.updateProgress("plan-switch",
                new AcademicProgressUpdate("1986", java.util.List.of()));

        Integer count = db.queryForObject("""
                SELECT COUNT(*) FROM academic_approved_subjects
                WHERE user_id = ? AND career_code = ?
                  AND plan_code = ? AND subject_code = ?
                """, Integer.class, student.getId(), "036", "test-plan", "T01");

        assertEquals(1, count);

        var current = progressService.getProgress("plan-switch");
        assertEquals("1986", current.planCode());
        assertTrue(current.approvedSubjects().isEmpty());

        progressService.updateProgress("plan-switch",
                new AcademicProgressUpdate("test-plan", java.util.List.of()));

        var restored = progressService.getProgress("plan-switch");
        assertEquals(1, restored.approvedSubjects().size());
        assertEquals("T01", restored.approvedSubjects().get(0).subjectCode());
    }

}
