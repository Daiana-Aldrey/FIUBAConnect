package ar.edu.uba.fiuba.connect.academic.application;

import ar.edu.uba.fiuba.connect.user.domain.User;
import ar.edu.uba.fiuba.connect.user.infrastructure.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * Una materia aprobada no se puede cambiar. Sin @Transactional a propósito: el servicio
 * abre su propia transacción y el rechazo debe revertirse solo.
 */
@Testcontainers
@SpringBootTest
@ActiveProfiles("test")
class AcademicApprovedLockIntegrationTest {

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
    @Autowired AcademicProgressService progress;

    private static final List<String> CBC = List.of("03", "24", "40", "62", "66", "90");

    private String estudianteConVerificado() {
        String googleId = "lock-" + UUID.randomUUID();
        var user = User.register(googleId, googleId + "@fi.uba.ar", "Prueba", "Bloqueo");
        user.getPersonalData().update("Prueba", "Bloqueo", "036", null, null);
        users.saveAndFlush(user);

        db.update("""
                INSERT INTO academic_catalog_reviews (career_code, plan_code, verified)
                SELECT ?, ?, ? WHERE NOT EXISTS (
                    SELECT 1 FROM academic_catalog_reviews WHERE career_code = ? AND plan_code = ?)
                """, "036", "2023", true, "036", "2023");
        return googleId;
    }

    private static List<AcademicProgressUpdate.Approved> aprobadasIniciales(Integer grade) {
        var items = new java.util.ArrayList<AcademicProgressUpdate.Approved>();
        for (String code : CBC) {
            items.add(new AcademicProgressUpdate.Approved(code, null, null));
        }
        items.add(new AcademicProgressUpdate.Approved("TB021", grade, LocalDate.of(2025, 3, 1)));
        return items;
    }

    @Test
    void noPermiteQuitarNiCambiarUnaMateriaAprobada() {
        String googleId = estudianteConVerificado();

        progress.updateProgress(googleId,
                new AcademicProgressUpdate("2023", aprobadasIniciales(8)));

        // Quitar TB021 del pedido
        var sinTb021 = aprobadasIniciales(8).stream()
                .filter(a -> !a.subjectCode().equals("TB021")).toList();
        var quitar = assertThrows(ResponseStatusException.class,
                () -> progress.updateProgress(googleId, new AcademicProgressUpdate("2023", sinTb021)));
        assertEquals(HttpStatus.CONFLICT, quitar.getStatusCode());

        // Cambiar la nota de TB021
        var conOtraNota = assertThrows(ResponseStatusException.class,
                () -> progress.updateProgress(googleId,
                        new AcademicProgressUpdate("2023", aprobadasIniciales(9))));
        assertEquals(HttpStatus.CONFLICT, conOtraNota.getStatusCode());

        // El estado guardado no cambió: TB021 sigue aprobada con nota 8
        Integer grade = db.queryForObject(
                "SELECT grade FROM academic_approved_subjects WHERE user_id = "
                        + "(SELECT id FROM users WHERE google_id = ?) AND subject_code = 'TB021'",
                Integer.class, googleId);
        assertEquals(8, grade);
    }
}
