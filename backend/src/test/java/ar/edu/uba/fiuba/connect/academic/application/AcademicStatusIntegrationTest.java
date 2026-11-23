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

        // Una materia aprobada no se puede borrar del historial
        var borrar = org.junit.jupiter.api.Assertions.assertThrows(
                org.springframework.web.server.ResponseStatusException.class,
                () -> progressService.updateProgress("progress-one",
                        new AcademicProgressUpdate("test-plan", java.util.List.of())));
        assertEquals(org.springframework.http.HttpStatus.CONFLICT, borrar.getStatusCode());

        var sigue = progressService.getProgress("progress-one");
        assertEquals(1, sigue.approvedSubjects().size());
        assertEquals(1, service.getStatus("progress-one").approvedCount());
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
                new AcademicProgressUpdate("2023", java.util.List.of()));

        var result = progressService.getProgress("empty-plan");

        assertEquals("2023", result.planCode());
        assertTrue(result.historyLoaded());
        assertTrue(sinCbcAutomatico(result.approvedSubjects()).isEmpty());
        assertTrue(service.getStatus("empty-plan").catalogAvailable());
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
                new AcademicProgressUpdate("2023", java.util.List.of()));

        Integer count = db.queryForObject("""
                SELECT COUNT(*) FROM academic_approved_subjects
                WHERE user_id = ? AND career_code = ?
                  AND plan_code = ? AND subject_code = ?
                """, Integer.class, student.getId(), "036", "test-plan", "T01");

        assertEquals(1, count);

        var current = progressService.getProgress("plan-switch");
        assertEquals("2023", current.planCode());
        assertTrue(sinCbcAutomatico(current.approvedSubjects()).isEmpty());

        progressService.selectPlan("plan-switch", "test-plan");

        var restored = progressService.getProgress("plan-switch");
        assertEquals(1, restored.approvedSubjects().size());
        assertEquals("T01", restored.approvedSubjects().get(0).subjectCode());
    }


    @Test
    @Transactional
    void exigeCbcCompletoYCreditosMinimos() {
        var student = User.register(
                "cbc-requirements-test",
                "cbc-requirements@fi.uba.ar",
                "Prueba",
                "Requisitos");

        student.getPersonalData().update(
                "Prueba", "Requisitos", "036", null, null);

        student = users.saveAndFlush(student);

        prepararPlan(student.getId());

        // Seis materias de CBC de 10 créditos cada una.
        for (int i = 1; i <= 6; i++) {
            db.update("""
                    INSERT INTO academic_subjects
                        (career_code, plan_code, code, name, credits, is_cbc)
                    VALUES (?, ?, ?, ?, ?, TRUE)
                    """,
                    "036", "test-plan",
                    "CBC" + i, "Materia CBC " + i, 10);
        }

        // Materia adicional para alcanzar los créditos necesarios.
        db.update("""
                INSERT INTO academic_subjects
                    (career_code, plan_code, code, name, credits)
                VALUES (?, ?, ?, ?, ?)
                """,
                "036", "test-plan",
                "EXTRA", "Materia adicional", 100);

        // Exige 120 créditos y CBC completo.
        db.update("""
                INSERT INTO academic_subjects
                    (career_code, plan_code, code, name,
                     credits, min_approved_credits, requires_cbc)
                VALUES (?, ?, ?, ?, ?, ?, TRUE)
                """,
                "036", "test-plan",
                "ESPECIAL", "Materia con requisitos", 0, 120);

        // No exige CBC ni créditos mínimos.
        db.update("""
                INSERT INTO academic_subjects
                    (career_code, plan_code, code, name)
                VALUES (?, ?, ?, ?)
                """,
                "036", "test-plan",
                "LIBRE", "Materia sin requisitos");

        // Cinco materias del CBC aprobadas.
        for (int i = 1; i <= 5; i++) {
            db.update("""
                    INSERT INTO academic_approved_subjects
                        (user_id, career_code, plan_code, subject_code)
                    VALUES (?, ?, ?, ?)
                    """,
                    student.getId(), "036", "test-plan", "CBC" + i);
        }

        // Total: 150 créditos, pero CBC incompleto.
        db.update("""
                INSERT INTO academic_approved_subjects
                    (user_id, career_code, plan_code, subject_code)
                VALUES (?, ?, ?, ?)
                """,
                student.getId(), "036", "test-plan", "EXTRA");

        var incomplete = service.getStatus("cbc-requirements-test");

        assertFalse(incomplete.subjects().stream()
                .filter(s -> s.code().equals("ESPECIAL"))
                .findFirst().orElseThrow().eligible());

        assertTrue(incomplete.subjects().stream()
                .filter(s -> s.code().equals("LIBRE"))
                .findFirst().orElseThrow().eligible());

        // Se completa el CBC: 160 créditos.
        db.update("""
                INSERT INTO academic_approved_subjects
                    (user_id, career_code, plan_code, subject_code)
                VALUES (?, ?, ?, ?)
                """,
                student.getId(), "036", "test-plan", "CBC6");

        var complete = service.getStatus("cbc-requirements-test");

        assertTrue(complete.subjects().stream()
                .filter(s -> s.code().equals("ESPECIAL"))
                .findFirst().orElseThrow().eligible());

        // CBC completo, pero solamente 60 créditos.
        db.update("""
                DELETE FROM academic_approved_subjects
                WHERE user_id = ?
                  AND career_code = ?
                  AND plan_code = ?
                  AND subject_code = ?
                """,
                student.getId(), "036", "test-plan", "EXTRA");

        var insufficient = service.getStatus("cbc-requirements-test");

        assertFalse(insufficient.subjects().stream()
                .filter(s -> s.code().equals("ESPECIAL"))
                .findFirst().orElseThrow().eligible());
    }




    @Test
    void clasificaCatalogoPlan2023() {
        var counts = db.queryForMap("""
                SELECT
                    COUNT(*) AS total,
                    COUNT(*) FILTER (
                        WHERE category = 'CBC'
                    ) AS cbc,
                    COUNT(*) FILTER (
                        WHERE category = 'Materias Obligatorias'
                    ) AS obligatorias,
                    COUNT(*) FILTER (
                        WHERE category = 'Materias Electivas'
                    ) AS electivas,
                    COUNT(*) FILTER (
                        WHERE category = 'Trabajo Integrador Final'
                    ) AS fin_carrera,
                    COUNT(*) FILTER (
                        WHERE category = 'Sin clasificar'
                    ) AS sin_clasificar,
                    COALESCE(SUM(credits) FILTER (
                        WHERE category = 'CBC'
                    ), 0) AS creditos_cbc,
                    COALESCE(SUM(credits) FILTER (
                        WHERE category = 'Materias Obligatorias'
                    ), 0) AS creditos_obligatorios,
                    COALESCE(SUM(credits) FILTER (
                        WHERE category = 'Trabajo Integrador Final'
                    ), 0) AS creditos_finales
                FROM academic_subjects
                WHERE career_code = '036'
                  AND plan_code = '2023'
                """);

        assertEquals(53L, ((Number) counts.get("total")).longValue());
        assertEquals(6L, ((Number) counts.get("cbc")).longValue());
        assertEquals(24L, ((Number) counts.get("obligatorias")).longValue());
        assertEquals(22L, ((Number) counts.get("electivas")).longValue());
        assertEquals(1L, ((Number) counts.get("fin_carrera")).longValue());
        assertEquals(0L, ((Number) counts.get("sin_clasificar")).longValue());

        assertEquals(38L, ((Number) counts.get("creditos_cbc")).longValue());
        assertEquals(152L, ((Number) counts.get("creditos_obligatorios")).longValue());
        assertEquals(12L, ((Number) counts.get("creditos_finales")).longValue());

        Boolean verified = db.queryForObject("""
                SELECT verified
                FROM academic_catalog_reviews
                WHERE career_code = '036'
                  AND plan_code = '2023'
                """, Boolean.class);

        assertEquals(Boolean.TRUE, verified);
    }


    @Test
    @Transactional
    void devuelveCreditosYCategorias() throws Exception {
        var student = User.register(
                "credits-categories-test",
                "credits-categories@fi.uba.ar",
                "Prueba",
                "Creditos");

        student.getPersonalData().update(
                "Prueba", "Creditos", "036", null, null);

        student = users.saveAndFlush(student);

        prepararPlan(student.getId());

        db.update("""
                INSERT INTO academic_subjects
                    (career_code, plan_code, code, name, credits, category)
                VALUES (?, ?, ?, ?, ?, ?)
                """,
                "036", "test-plan", "CRED1",
                "CBC de prueba", 6, "CBC");

        db.update("""
                INSERT INTO academic_subjects
                    (career_code, plan_code, code, name, credits, category)
                VALUES (?, ?, ?, ?, ?, ?)
                """,
                "036", "test-plan", "CRED2",
                "Obligatoria de prueba", 4, "Materias Obligatorias");

        // Historial vacío: ninguna materia aprobada.
        var empty = service.getStatus("credits-categories-test");

        assertTrue(empty.catalogAvailable());
        assertEquals(0, empty.approvedCredits());
        assertEquals(0, empty.approvedCount());
        assertEquals(2, empty.subjects().size());

        // Registrar las dos materias como aprobadas.
        progressService.updateProgress(
                "credits-categories-test",
                new AcademicProgressUpdate(
                        "test-plan",
                        java.util.List.of(
                                new AcademicProgressUpdate.Approved(
                                        "CRED1", 8, null),
                                new AcademicProgressUpdate.Approved(
                                        "CRED2", 9, null)
                        )
                )
        );

        var result = service.getStatus("credits-categories-test");

        assertEquals(10, result.approvedCredits());
        assertEquals(2, result.approvedCount());

        var cbc = result.subjects().stream()
                .filter(s -> s.code().equals("CRED1"))
                .findFirst().orElseThrow();

        var obligatory = result.subjects().stream()
                .filter(s -> s.code().equals("CRED2"))
                .findFirst().orElseThrow();

        assertTrue(cbc.approved());
        assertEquals(6, cbc.credits());
        assertEquals("CBC", cbc.category());

        assertTrue(obligatory.approved());
        assertEquals(4, obligatory.credits());
        assertEquals("Materias Obligatorias", obligatory.category());

        // Comprobar también la respuesta HTTP de la API.
        mvc.perform(get("/academic/status")
                        .with(oidcLogin().idToken(
                                token -> token.subject("credits-categories-test"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.approvedCredits").value(10))
                .andExpect(jsonPath("$.approvedCount").value(2))
                .andExpect(jsonPath("$.subjects.length()").value(2))
                .andExpect(jsonPath("$.subjects[0].code").value("CRED1"))
                .andExpect(jsonPath("$.subjects[0].credits").value(6))
                .andExpect(jsonPath("$.subjects[0].category").value("CBC"))
                .andExpect(jsonPath("$.subjects[1].code").value("CRED2"))
                .andExpect(jsonPath("$.subjects[1].credits").value(4))
                .andExpect(jsonPath("$.subjects[1].category")
                        .value("Materias Obligatorias"));

        // Una materia aprobada no se puede quitar: vaciar el historial es rechazado y los créditos se mantienen.
        var vaciar = org.junit.jupiter.api.Assertions.assertThrows(
                org.springframework.web.server.ResponseStatusException.class,
                () -> progressService.updateProgress(
                        "credits-categories-test",
                        new AcademicProgressUpdate("test-plan", java.util.List.of())));
        assertEquals(org.springframework.http.HttpStatus.CONFLICT, vaciar.getStatusCode());

        var kept = service.getStatus("credits-categories-test");

        assertEquals(10, kept.approvedCredits());
        assertEquals(2, kept.approvedCount());
        assertEquals(2, kept.subjects().size());
    }


    @Test
    @Transactional
    void informaMotivosDeBloqueo() {
        var student = User.register(
                "blocking-reasons-test",
                "blocking-reasons@fi.uba.ar",
                "Prueba", "Bloqueos");

        student.getPersonalData().update(
                "Prueba", "Bloqueos", "036", null, null);

        student = users.saveAndFlush(student);
        prepararPlan(student.getId());

        // Dos materias de CBC, cinco créditos cada una.
        db.update("""
                INSERT INTO academic_subjects
                    (career_code, plan_code, code, name, credits, is_cbc)
                VALUES
                    ('036', 'test-plan', 'BLK-C1', 'CBC Uno', 5, TRUE),
                    ('036', 'test-plan', 'BLK-C2', 'CBC Dos', 5, TRUE)
                """);

        // Materia que funciona como correlativa.
        db.update("""
                INSERT INTO academic_subjects
                    (career_code, plan_code, code, name, credits)
                VALUES
                    ('036', 'test-plan', 'BLK-BASE', 'Materia Base', 20)
                """);

        // Requiere una correlativa, CBC completo y 30 créditos.
        db.update("""
                INSERT INTO academic_subjects
                    (career_code, plan_code, code, name,
                     credits, min_approved_credits, requires_cbc)
                VALUES
                    ('036', 'test-plan', 'BLK-TARGET',
                     'Materia Bloqueada', 6, 30, TRUE)
                """);

        db.update("""
                INSERT INTO academic_prerequisites
                    (career_code, plan_code, subject_code, required_code)
                VALUES
                    ('036', 'test-plan', 'BLK-TARGET', 'BLK-BASE')
                """);

        // CASO 1: ningún requisito cumplido.
        var initial = service.getStatus("blocking-reasons-test");

        var blocked = initial.subjects().stream()
                .filter(s -> s.code().equals("BLK-TARGET"))
                .findFirst().orElseThrow();

        assertFalse(blocked.eligible());
        assertEquals(0, initial.approvedCredits());

        assertEquals(java.util.List.of(
                "Correlativas pendientes: Materia Base",
                "Faltan 30 créditos aprobados (mínimo: 30)",
                "CBC incompleto: faltan 2 materias"
        ), blocked.blockingReasons());

        // CASO 2: al guardar el progreso el CBC se aprueba solo; faltan la correlativa y créditos.
        progressService.updateProgress(
                "blocking-reasons-test",
                new AcademicProgressUpdate(
                        "test-plan",
                        java.util.List.of(
                                new AcademicProgressUpdate.Approved(
                                        "BLK-C1", 9, null)
                        )
                )
        );

        var partial = service.getStatus("blocking-reasons-test");

        var partialSubject = partial.subjects().stream()
                .filter(s -> s.code().equals("BLK-TARGET"))
                .findFirst().orElseThrow();

        assertEquals(10, partial.approvedCredits());
        assertFalse(partialSubject.eligible());

        assertEquals(java.util.List.of(
                "Correlativas pendientes: Materia Base",
                "Faltan 20 créditos aprobados (mínimo: 30)"
        ), partialSubject.blockingReasons());

        // CASO 3: completó CBC y alcanzó los 30 créditos.
        progressService.updateProgress(
                "blocking-reasons-test",
                new AcademicProgressUpdate(
                        "test-plan",
                        java.util.List.of(
                                new AcademicProgressUpdate.Approved(
                                        "BLK-BASE", 8, null),
                                new AcademicProgressUpdate.Approved(
                                        "BLK-C1", 9, null),
                                new AcademicProgressUpdate.Approved(
                                        "BLK-C2", 8, null)
                        )
                )
        );

        var complete = service.getStatus("blocking-reasons-test");

        var available = complete.subjects().stream()
                .filter(s -> s.code().equals("BLK-TARGET"))
                .findFirst().orElseThrow();

        assertEquals(30, complete.approvedCredits());
        assertTrue(available.eligible());
        assertTrue(available.blockingReasons().isEmpty());

        // CASO 4: la materia ya fue aprobada.
        progressService.updateProgress(
                "blocking-reasons-test",
                new AcademicProgressUpdate(
                        "test-plan",
                        java.util.List.of(
                                new AcademicProgressUpdate.Approved(
                                        "BLK-BASE", 8, null),
                                new AcademicProgressUpdate.Approved(
                                        "BLK-C1", 9, null),
                                new AcademicProgressUpdate.Approved(
                                        "BLK-C2", 8, null),
                                new AcademicProgressUpdate.Approved(
                                        "BLK-TARGET", 10, null)
                        )
                )
        );

        var finalStatus = service.getStatus("blocking-reasons-test");

        var approved = finalStatus.subjects().stream()
                .filter(s -> s.code().equals("BLK-TARGET"))
                .findFirst().orElseThrow();

        assertEquals(36, finalStatus.approvedCredits());
        assertTrue(approved.approved());
        assertFalse(approved.eligible());
        assertTrue(approved.blockingReasons().isEmpty());
    }


    @Test
    @Transactional
    void limitaCreditosElectivosPlan2023() {
        String googleId = "plan2023-credit-limit";

        var student = User.register(
                googleId,
                "plan2023-credit-limit@fi.uba.ar",
                "Prueba", "Creditos");

        student.getPersonalData().update(
                "Prueba", "Creditos", "036", null, null);

        student = users.saveAndFlush(student);

        progressService.selectPlan(googleId, "2023");

        assertTrue(service.getStatus(googleId).catalogAvailable());

        // CASO 1: recién elegido el plan, solo el CBC aprobado automáticamente (38 créditos).
        var empty = service.getStatus(googleId);

        assertTrue(empty.catalogAvailable());
        assertNotNull(empty.creditProgress());
        assertEquals(226, empty.creditProgress().requiredCredits());
        assertEquals(38, empty.creditProgress().countedCredits());
        assertEquals(188, empty.creditProgress().remainingCredits());
        assertEquals(16.8, empty.creditProgress().percentage(), 0.001);

        // CASO 2: cinco electivas de 6 créditos = 30 créditos.
        assertEquals(5, db.update("""
                INSERT INTO academic_approved_subjects
                    (user_id, career_code, plan_code, subject_code)
                SELECT ?, career_code, plan_code, code
                FROM academic_subjects
                WHERE career_code = '036'
                  AND plan_code = '2023'
                  AND code IN (
                      'TB027',
                      'CB101',
                      'P23-CRI1',
                      'P23-CRI2',
                      'P23-SD2'
                  )
                """, student.getId()));

        var electives = service.getStatus(googleId);

        assertEquals(68, electives.approvedCredits());
        assertEquals(62, electives.creditProgress().countedCredits());
        assertEquals(164, electives.creditProgress().remainingCredits());
        assertEquals(27.4, electives.creditProgress().percentage(), 0.001);

        var electiveGroup = electives.creditProgress().categories().stream()
                .filter(c -> c.category().equals("Materias Electivas"))
                .findFirst().orElseThrow();

        assertEquals(24, electiveGroup.requiredCredits());
        assertEquals(30, electiveGroup.approvedCredits());
        assertEquals(24, electiveGroup.countedCredits());

        // CASO 3: aprobar TIF y todas las obligatorias excepto Organización del Computador
        // (6 créditos). El CBC ya estaba aprobado.
        assertEquals(24, db.update("""
                INSERT INTO academic_approved_subjects
                    (user_id, career_code, plan_code, subject_code)
                SELECT ?, career_code, plan_code, code
                FROM academic_subjects
                WHERE career_code = '036'
                  AND plan_code = '2023'
                  AND category IN (
                      'CBC',
                      'Materias Obligatorias',
                      'Trabajo Integrador Final'
                  )
                  AND code <> 'TB023'
                ON CONFLICT DO NOTHING
                """, student.getId()));

        var incomplete = service.getStatus(googleId);

        assertEquals(226, incomplete.approvedCredits());
        assertEquals(220, incomplete.creditProgress().countedCredits());
        assertEquals(6, incomplete.creditProgress().remainingCredits());
        assertEquals(97.3, incomplete.creditProgress().percentage(), 0.001);

        // CASO 4: aprobar la última materia obligatoria.
        assertEquals(1, db.update("""
                INSERT INTO academic_approved_subjects
                    (user_id, career_code, plan_code, subject_code)
                VALUES (?, '036', '2023', 'TB023')
                """, student.getId()));

        var complete = service.getStatus(googleId);

        assertEquals(232, complete.approvedCredits());
        assertEquals(226, complete.creditProgress().countedCredits());
        assertEquals(0, complete.creditProgress().remainingCredits());
        assertEquals(100.0, complete.creditProgress().percentage(), 0.001);

        assertEquals(4, complete.creditProgress().categories().size());

        assertTrue(complete.creditProgress().categories().stream()
                .allMatch(c -> c.countedCredits() == c.requiredCredits()));
    }


    @Test
    @Transactional
    void excluyePlan1986() throws Exception {
        String googleId = "legacy-plan-disabled";

        var student = User.register(
                googleId,
                "legacy-plan-disabled@fi.uba.ar",
                "Prueba", "Plan");

        student.getPersonalData().update(
                "Prueba", "Plan", "036", null, null);

        users.saveAndFlush(student);

        // Solo debe ofrecerse el Plan 2023.
        mvc.perform(get("/academic/plans")
                        .with(oidcLogin().idToken(
                                token -> token.subject(googleId))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].code").value("2023"))
                .andExpect(jsonPath("$[0].catalogAvailable").value(true))
                .andExpect(jsonPath("$[1]").doesNotExist());

        // La API tampoco debe permitir seleccionar el plan antiguo.
        var selectionError = assertThrows(
                org.springframework.web.server.ResponseStatusException.class,
                () -> progressService.selectPlan(googleId, "1986"));

        assertEquals(
                org.springframework.http.HttpStatus.BAD_REQUEST,
                selectionError.getStatusCode()
        );

        var progressError = assertThrows(
                org.springframework.web.server.ResponseStatusException.class,
                () -> progressService.updateProgress(
                        googleId,
                        new AcademicProgressUpdate(
                                "1986", java.util.List.of()
                        )
                )
        );

        assertEquals(
                org.springframework.http.HttpStatus.BAD_REQUEST,
                progressError.getStatusCode()
        );

        // Los metadatos del plan permanecen en la base.
        Boolean enabled = db.queryForObject("""
                SELECT enabled
                FROM academic_plans
                WHERE career_code = '036'
                  AND code = '1986'
                """, Boolean.class);

        assertEquals(Boolean.FALSE, enabled);
    }


    @Test
    void retiraCatalogoPlan1986() {
        Integer subjects = db.queryForObject("""
                SELECT COUNT(*)
                FROM academic_subjects
                WHERE career_code = '036'
                  AND plan_code = '1986'
                """, Integer.class);

        Integer prerequisites = db.queryForObject("""
                SELECT COUNT(*)
                FROM academic_prerequisites
                WHERE career_code = '036'
                  AND plan_code = '1986'
                """, Integer.class);

        Boolean enabled = db.queryForObject("""
                SELECT enabled
                FROM academic_plans
                WHERE career_code = '036'
                  AND code = '1986'
                """, Boolean.class);

        assertEquals(0, subjects);
        assertEquals(0, prerequisites);
        assertEquals(Boolean.FALSE, enabled);
    }


    @Test
    @Transactional
    void publicaCatalogoPlan2023() throws Exception {
        String googleId = "public-catalog-2023";

        var student = User.register(
                googleId,
                "public-catalog-2023@fi.uba.ar",
                "Prueba", "Catalogo");

        student.getPersonalData().update(
                "Prueba", "Catalogo", "036", null, null);

        users.saveAndFlush(student);

        progressService.selectPlan(googleId, "2023");

        var result = service.getStatus(googleId);

        assertEquals("2023", result.planCode());
        assertTrue(result.catalogAvailable());
        assertFalse(result.historyLoaded());
        assertEquals(53, result.subjects().size());
        assertEquals(38, result.approvedCredits());

        assertNotNull(result.creditProgress());
        assertEquals(226, result.creditProgress().requiredCredits());
        assertEquals(38, result.creditProgress().countedCredits());

        mvc.perform(get("/academic/status")
                        .with(oidcLogin().idToken(
                                token -> token.subject(googleId))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.planCode").value("2023"))
                .andExpect(jsonPath("$.catalogAvailable").value(true))
                .andExpect(jsonPath("$.subjects.length()").value(53))
                .andExpect(jsonPath("$.approvedCredits").value(38))
                .andExpect(jsonPath("$.creditProgress.requiredCredits")
                        .value(226));

        mvc.perform(get("/academic/plans")
                        .with(oidcLogin().idToken(
                                token -> token.subject(googleId))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].code").value("2023"))
                .andExpect(jsonPath("$[0].catalogAvailable").value(true))
                .andExpect(jsonPath("$[1]").doesNotExist());
    }



    @Test
    @Transactional
    void verificaFlujoAcademicoPorApi() throws Exception {
        String firstId = "academic-api-first";
        String secondId = "academic-api-second";

        var first = User.register(
                firstId, "academic-api-first@fi.uba.ar",
                "Primero", "Prueba");

        first.getPersonalData().update(
                "Primero", "Prueba", "036", null, null);

        users.saveAndFlush(first);

        var second = User.register(
                secondId, "academic-api-second@fi.uba.ar",
                "Segundo", "Prueba");

        second.getPersonalData().update(
                "Segundo", "Prueba", "036", null, null);

        users.saveAndFlush(second);

        progressService.selectPlan(firstId, "2023");
        progressService.selectPlan(secondId, "2023");

        // Guardar dos materias desde el endpoint HTTP.
        mvc.perform(
                org.springframework.test.web.servlet.request
                        .MockMvcRequestBuilders.put("/academic/progress")
                        .with(oidcLogin().idToken(
                                token -> token.subject(firstId)))
                        .with(
                                org.springframework.security.test.web.servlet
                                        .request.SecurityMockMvcRequestPostProcessors
                                        .csrf()
                        )
                        .contentType(
                                org.springframework.http.MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "planCode": "2023",
                                  "approvedSubjects": [
                                    {
                                      "subjectCode": "03",
                                      "grade": 8,
                                      "approvedOn": "2026-10-01"
                                    },
                                    {
                                      "subjectCode": "90",
                                      "grade": 9,
                                      "approvedOn": null
                                    }
                                  ]
                                }
                                """))
                .andExpect(status().isNoContent());

        // El estudiante recupera su historial con notas y fecha.
        mvc.perform(get("/academic/progress")
                        .with(oidcLogin().idToken(
                                token -> token.subject(firstId))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.planCode").value("2023"))
                .andExpect(jsonPath("$.historyLoaded").value(true))
                .andExpect(jsonPath("$.approvedSubjects.length()").value(6))
                .andExpect(jsonPath("$.approvedSubjects[0].subjectCode")
                        .value("03"))
                .andExpect(jsonPath("$.approvedSubjects[0].grade")
                        .value(8))
                .andExpect(jsonPath("$.approvedSubjects[0].approvedOn")
                        .value("2026-10-01"));

        // El cálculo académico refleja las aprobaciones.
        mvc.perform(get("/academic/status")
                        .with(oidcLogin().idToken(
                                token -> token.subject(firstId))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.catalogAvailable").value(true))
                .andExpect(jsonPath("$.approvedCount").value(6))
                .andExpect(jsonPath("$.approvedCredits").value(38))
                .andExpect(jsonPath("$.creditProgress.countedCredits")
                        .value(38));

        // Otro estudiante no puede ver esas aprobaciones: solo tiene su CBC automático, sin notas.
        mvc.perform(get("/academic/progress")
                        .with(oidcLogin().idToken(
                                token -> token.subject(secondId))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.approvedSubjects.length()").value(6))
                .andExpect(jsonPath("$.approvedSubjects[?(@.grade)]").isEmpty());

        mvc.perform(get("/academic/status")
                        .with(oidcLogin().idToken(
                                token -> token.subject(secondId))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.approvedCount").value(6))
                .andExpect(jsonPath("$.approvedCredits").value(38));

        // Una materia aprobada guardada no se puede quitar: vaciar el historial se rechaza.
        mvc.perform(
                org.springframework.test.web.servlet.request
                        .MockMvcRequestBuilders.put("/academic/progress")
                        .with(oidcLogin().idToken(
                                token -> token.subject(firstId)))
                        .with(
                                org.springframework.security.test.web.servlet
                                        .request.SecurityMockMvcRequestPostProcessors
                                        .csrf()
                        )
                        .contentType(
                                org.springframework.http.MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "planCode": "2023",
                                  "approvedSubjects": []
                                }
                                """))
                .andExpect(status().isConflict());

        mvc.perform(get("/academic/status")
                        .with(oidcLogin().idToken(
                                token -> token.subject(firstId))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.historyLoaded").value(true))
                .andExpect(jsonPath("$.approvedCount").value(6))
                .andExpect(jsonPath("$.approvedCredits").value(38));
    }

    @Test
    @Transactional
    void rechazaActualizacionesInvalidasPorApi() throws Exception {
        String googleId = "academic-api-validation";

        var student = User.register(
                googleId, "academic-api-validation@fi.uba.ar",
                "Prueba", "Validacion");

        student.getPersonalData().update(
                "Prueba", "Validacion", "036", null, null);

        users.saveAndFlush(student);
        progressService.selectPlan(googleId, "2023");

        // Guardar primero una aprobación válida.
        progressService.updateProgress(
                googleId,
                new AcademicProgressUpdate(
                        "2023",
                        java.util.List.of(
                                new AcademicProgressUpdate.Approved(
                                        "03", 8, null)
                        )
                )
        );

        String[] invalidRequests = {
                // Nota menor que 4.
                """
                {
                  "planCode": "2023",
                  "approvedSubjects": [
                    {"subjectCode": "03", "grade": 3}
                  ]
                }
                """,

                // Nota mayor que 10.
                """
                {
                  "planCode": "2023",
                  "approvedSubjects": [
                    {"subjectCode": "03", "grade": 11}
                  ]
                }
                """,

                // Código inexistente.
                """
                {
                  "planCode": "2023",
                  "approvedSubjects": [
                    {"subjectCode": "MATERIA-INEXISTENTE"}
                  ]
                }
                """,

                // Materia repetida.
                """
                {
                  "planCode": "2023",
                  "approvedSubjects": [
                    {"subjectCode": "03"},
                    {"subjectCode": "03"}
                  ]
                }
                """,

                // Fecha futura.
                """
                {
                  "planCode": "2023",
                  "approvedSubjects": [
                    {
                      "subjectCode": "03",
                      "approvedOn": "2099-01-01"
                    }
                  ]
                }
                """,

                // Plan deshabilitado.
                """
                {
                  "planCode": "1986",
                  "approvedSubjects": []
                }
                """
        };

        for (String request : invalidRequests) {
            mvc.perform(
                    org.springframework.test.web.servlet.request
                            .MockMvcRequestBuilders.put("/academic/progress")
                            .with(oidcLogin().idToken(
                                    token -> token.subject(googleId)))
                            .with(
                                    org.springframework.security.test.web.servlet
                                            .request.SecurityMockMvcRequestPostProcessors
                                            .csrf()
                            )
                            .contentType(
                                    org.springframework.http.MediaType.APPLICATION_JSON)
                            .content(request))
                    .andExpect(status().isBadRequest());
        }

        // Ningún intento inválido debe borrar la aprobación original.
        var saved = progressService.getProgress(googleId);

        assertEquals("2023", saved.planCode());
        assertTrue(saved.historyLoaded());
        assertEquals(1, sinCbcAutomatico(saved.approvedSubjects()).size());
        assertEquals("03", saved.approvedSubjects().get(0).subjectCode());
        assertEquals(8, saved.approvedSubjects().get(0).grade());

        assertEquals(38, service.getStatus(googleId).approvedCredits());
    }

    @Test
    void bloqueaAccesoAnonimoAcademico() throws Exception {
        mvc.perform(get("/academic/status"))
                .andExpect(status().isUnauthorized());

        mvc.perform(get("/academic/progress"))
                .andExpect(status().isUnauthorized());

        mvc.perform(get("/academic/plans"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @Transactional
    void guardaCursadasSinContarlasComoAprobadas() {
        String id = "academic-course-progress";

        var student = User.register(
                id, "academic-course-progress@fi.uba.ar",
                "Prueba", "Cursada");

        student.getPersonalData().update(
                "Prueba", "Cursada", "036", null, null);

        users.saveAndFlush(student);
        progressService.selectPlan(id, "2023");

        progressService.updateProgress(
                id,
                new AcademicProgressUpdate(
                        "2023",
                        java.util.List.of(
                                new AcademicProgressUpdate.Approved(
                                        "03", 8, null)),
                        java.util.List.of(
                                new AcademicProgressUpdate.Course(
                                        "90", "IN_PROGRESS", null, null),
                                new AcademicProgressUpdate.Course(
                                        "62", "COMPLETED", 7, null))
                )
        );

        var saved = progressService.getProgress(id);

        assertEquals(1, sinCbcAutomatico(saved.approvedSubjects()).size());
        assertEquals(2, saved.courses().size());
        assertEquals(38, service.getStatus(id).approvedCredits());

        assertThrows(
                org.springframework.web.server.ResponseStatusException.class,
                () -> progressService.updateProgress(
                        id,
                        new AcademicProgressUpdate(
                                "2023",
                                java.util.List.of(
                                        new AcademicProgressUpdate.Approved(
                                                "03", 8, null)),
                                java.util.List.of(
                                        new AcademicProgressUpdate.Course(
                                                "03", "IN_PROGRESS",
                                                null, null))
                        )
                )
        );

        assertEquals(
                2,
                progressService.getProgress(id).courses().size()
        );

        progressService.updateProgress(
                id,
                new AcademicProgressUpdate(
                        "2023",
                        java.util.List.of(
                                new AcademicProgressUpdate.Approved(
                                        "03", 8, null)),
                        java.util.List.of())
        );

        assertTrue(progressService.getProgress(id).historyLoaded());
        assertEquals(38, service.getStatus(id).approvedCredits());
        assertTrue(progressService.getProgress(id).courses().isEmpty());
    }

    @Test
    @Transactional
    void registraRecursadaAunqueLuegoApruebe() {
        String id = "retake-tracking-test";

        var student = User.register(
                id,
                "retake-tracking-test@fi.uba.ar",
                "Prueba",
                "Recursada");

        student.getPersonalData().update(
                "Prueba", "Recursada", "036", null, null);

        users.saveAndFlush(student);
        progressService.selectPlan(id, "2023");

        progressService.updateProgress(
                id,
                new AcademicProgressUpdate(
                        "2023",
                        java.util.List.of(),
                        java.util.List.of(),
                        java.util.List.of("62")
                )
        );

        assertEquals(
                38,
                service.getStatus(id).approvedCredits()
        );

        assertTrue(
                progressService.getProgress(id)
                        .retakenSubjects().contains("62")
        );

        progressService.updateProgress(
                id,
                new AcademicProgressUpdate(
                        "2023",
                        java.util.List.of(
                                new AcademicProgressUpdate.Approved(
                                        "62", 8, null)
                        ),
                        java.util.List.of(),
                        java.util.List.of("62")
                )
        );

        assertTrue(
                progressService.getProgress(id)
                        .retakenSubjects().contains("62")
        );

        assertEquals(
                38,
                service.getStatus(id).approvedCredits()
        );
    }

    private static final java.util.Set<String> CBC_2023 = java.util.Set.of("03", "24", "40", "62", "66", "90");

    // Las materias del CBC se aprueban solas (sin nota ni fecha) al elegir el plan o guardar el progreso.
    private static java.util.List<AcademicProgressUpdate.Approved> sinCbcAutomatico(
            java.util.List<AcademicProgressUpdate.Approved> approved) {
        return approved.stream()
                .filter(a -> !(CBC_2023.contains(a.subjectCode()) && a.grade() == null && a.approvedOn() == null))
                .toList();
    }
}
