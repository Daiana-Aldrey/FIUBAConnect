package ar.edu.uba.fiuba.connect.assistant.retrieval;

import ar.edu.uba.fiuba.connect.user.domain.User;
import ar.edu.uba.fiuba.connect.user.infrastructure.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Ejecuta las consultas del respondedor contra Postgres real, con el catálogo del Plan 2023
 * que siembra el arranque de la aplicación.
 */
@Testcontainers
@SpringBootTest
@ActiveProfiles("test")
class AcademicPlanAnswererIntegrationTest {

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
    @Autowired AcademicPlanAnswerer answerer;

    /** Estudiante con perfil en el Plan 2023 y las materias aprobadas indicadas. */
    private Long estudiante(String googleId, String... approvedCodes) {
        var user = User.register(googleId, googleId + "@fi.uba.ar", "Prueba", "Plan");
        user.getPersonalData().update("Prueba", "Plan", "036", null, null);
        user = users.saveAndFlush(user);

        db.update("""
                INSERT INTO academic_catalog_reviews (career_code, plan_code, verified)
                SELECT ?, ?, ? WHERE NOT EXISTS (
                    SELECT 1 FROM academic_catalog_reviews WHERE career_code = ? AND plan_code = ?)
                """, "036", "2023", true, "036", "2023");

        db.update("""
                INSERT INTO academic_profiles (user_id, career_code, plan_code, history_loaded)
                VALUES (?, ?, ?, ?)
                """, user.getId(), "036", "2023", true);

        for (String code : approvedCodes) {
            db.update("""
                    INSERT INTO academic_approved_subjects (user_id, career_code, plan_code, subject_code)
                    VALUES (?, ?, ?, ?)
                    """, user.getId(), "036", "2023", code);
        }
        return user.getId();
    }

    @Test
    @Transactional
    void listaSoloLasObligatoriasPendientesDelCuatrimestre() {
        // Ya aprobó AM II y Fundamentos de Programación (tercer cuatrimestre) y las CBC
        Long userId = estudiante("plan-pending-semester",
                "90", "40", "62", "66", "03", "24", "TB021", "CB001");

        String answer = answerer.answer(userId,
                "¿Qué materias obligatorias me faltan del tercer cuatrimestre?").orElseThrow();

        assertTrue(answer.contains("Introducción al Desarrollo de Software"), answer);
        assertFalse(answer.contains("Fundamentos de Programación"), answer);
        assertFalse(answer.contains("Análisis Matemático II"), answer);
    }

    @Test
    @Transactional
    void listaLasMateriasQueHabilitaAprobarOtra() {
        Long userId = estudiante("plan-enables", "CB001");

        String answer = answerer.answer(userId,
                "¿Qué materias habilita tener aprobada Análisis Matemático II?").orElseThrow();

        assertTrue(answer.contains("Probabilidad y Estadística"), answer);
        assertTrue(answer.contains("Modelación Numérica"), answer);
        assertTrue(answer.contains("Análisis Matemático III"), answer);
        assertFalse(answer.contains("Criptografía"), answer);
    }

    @Test
    @Transactional
    void pideAclararCuandoElNombreCoincideConVariasMaterias() {
        Long userId = estudiante("plan-enables-ambiguous", "CB001");

        String answer = answerer.answer(userId,
                "¿Qué materias habilita tener aprobada Análisis Matemático?").orElseThrow();

        assertTrue(answer.contains("¿Cuál querés consultar?"), answer);
        assertTrue(answer.contains("Análisis Matemático II"), answer);
        assertTrue(answer.contains("Análisis Matemático III"), answer);
        assertFalse(answer.contains("Probabilidad y Estadística"), answer);
    }

    @Test
    @Transactional
    void informaLosCreditosQueFaltan() {
        // CBC completo (38) + Fundamentos de Programación (6) + AM II (8) = 52 de 226
        Long userId = estudiante("plan-credits",
                "90", "40", "62", "66", "03", "24", "TB021", "CB001");

        String answer = answerer.answer(userId,
                "¿Cuántos créditos me faltan para terminar la carrera?").orElseThrow();

        assertTrue(answer.contains("**52**"), answer);
        assertTrue(answer.contains("**226**"), answer);
        assertTrue(answer.contains("**174**"), answer);
    }

    /** Comisión 05 de Taller de Programación en el período más reciente, con un docente y un horario. */
    private void comisionDeTaller() {
        Long subjectId = db.queryForObject(
                "SELECT id FROM academic_subjects WHERE career_code = ? AND plan_code = ? AND name = ?",
                Long.class, "036", "2023", "Taller de Programación");
        Long periodId = db.queryForObject(
                "SELECT id FROM academic_periods ORDER BY year DESC, semester DESC LIMIT 1", Long.class);

        Long sectionId = db.queryForObject("""
                INSERT INTO course_sections (subject_id, academic_period_id, course_code, campus, modality)
                VALUES (?, ?, ?, ?, ?) RETURNING id
                """, Long.class, subjectId, periodId, "05", "PASEO_COLON", "PRESENCIAL");

        db.update("INSERT INTO section_professors (section_id, professor) VALUES (?, ?)",
                sectionId, "Maulhardt Martin Enrique");
        db.update("""
                INSERT INTO section_schedules (section_id, day_of_week, start_time, end_time, class_type)
                VALUES (?, ?, ?, ?, ?)
                """, sectionId, "Viernes", java.sql.Time.valueOf("09:00:00"),
                java.sql.Time.valueOf("11:00:00"), "Teórica");
    }

    @Test
    @Transactional
    void indicaDiaYHorarioDeLaComisionSinInventarAula() {
        Long userId = estudiante("plan-section-schedule");
        comisionDeTaller();

        String answer = answerer.answer(userId,
                "¿En qué aula es la comisión de Taller de Programación del viernes?").orElseThrow();

        assertTrue(answer.contains("Comisión 05"), answer);
        assertTrue(answer.contains("Viernes 09:00–11:00"), answer);
        assertTrue(answer.contains("no registra el aula"), answer);
    }

    @Test
    @Transactional
    void listaLosDocentesDeLaComision() {
        Long userId = estudiante("plan-section-professors");
        comisionDeTaller();

        String answer = answerer.answer(userId,
                "¿Quién es mi profesor de Taller de Programación?").orElseThrow();

        assertTrue(answer.contains("Comisión 05"), answer);
        assertTrue(answer.contains("Maulhardt Martin Enrique"), answer);
        assertTrue(answer.contains("no puedo saber cuál es la tuya"), answer);
    }

    @Test
    @Transactional
    void sinPerfilPideCargarSituacionAcademica() {
        var user = User.register("plan-no-profile", "plan-no-profile@fi.uba.ar", "Sin", "Perfil");
        user = users.saveAndFlush(user);

        String answer = answerer.answer(user.getId(),
                "¿Cuántos créditos me faltan para terminar la carrera?").orElseThrow();

        assertTrue(answer.contains("Situación Académica"), answer);
    }
}
