package ar.edu.uba.fiuba.connect.connection.infrastructure;

import org.springframework.boot.CommandLineRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.core.annotation.Order;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
@Profile("dev")
@Order(5)
public class ConnectionDemoSeed implements CommandLineRunner {

    private static final List<DemoUser> USERS = List.of(
            new DemoUser("seed-connection-1", "Lucía", "Martínez", List.of("DESARROLLO", "PROYECTOS", "INVESTIGACION"), "PASEO_COLON", "NOCHE"),
            new DemoUser("seed-connection-2", "Santiago", "Pérez", List.of("DESARROLLO", "IDIOMAS"), "PASEO_COLON", "NOCHE"),
            new DemoUser("seed-connection-3", "Camila", "Rossi", List.of("PROYECTOS", "EMPRENDIMIENTOS", "DEPORTES"), "LAS_HERAS", "MANANA"),
            new DemoUser("seed-connection-4", "Bruno", "Gómez", List.of("DESARROLLO", "INVESTIGACION"), "PASEO_COLON", "TARDE"),
            new DemoUser("seed-connection-5", "Valentina", "Sosa", List.of("TUTORIAS", "CULTURA", "IDIOMAS"), "LAS_HERAS", "TARDE"),
            new DemoUser("seed-connection-6", "Mateo", "Fernández", List.of("DEPORTES", "PROYECTOS"), "PASEO_COLON", "MANANA"),
            new DemoUser("seed-connection-7", "Sofía", "Díaz", List.of("DESARROLLO", "EMPRENDIMIENTOS", "PROYECTOS"), "PASEO_COLON", "NOCHE"),
            new DemoUser("seed-connection-8", "Joaquín", "López", List.of("INVESTIGACION", "TUTORIAS"), "LAS_HERAS", "MANANA"),
            new DemoUser("seed-connection-9", "Martina", "Acosta", List.of("IDIOMAS", "CULTURA", "DESARROLLO"), "PASEO_COLON", "TARDE"),
            new DemoUser("seed-connection-10", "Nicolás", "Herrera", List.of("EMPRENDIMIENTOS", "DEPORTES"), "LAS_HERAS", "NOCHE")
    );

    private final JdbcTemplate db;

    public ConnectionDemoSeed(JdbcTemplate db) {
        this.db = db;
    }

    @Override
    public void run(String... args) {
        for (DemoUser demoUser : USERS) {
            long userId = db.queryForObject("""
                    INSERT INTO users (google_id, onboarding_completed, account_status)
                    VALUES (?, TRUE, 'ACTIVE')
                    ON CONFLICT (google_id) DO UPDATE SET account_status = 'ACTIVE'
                    RETURNING id
                    """, Long.class, demoUser.googleId());

            db.update("""
                    INSERT INTO personal_data
                        (user_id, institutional_email, first_name, last_name, career_code, bio)
                    VALUES (?, ?, ?, ?, '036', 'Perfil demo para probar conexiones académicas.')
                    ON CONFLICT (user_id) DO UPDATE SET
                        first_name = EXCLUDED.first_name,
                        last_name = EXCLUDED.last_name,
                        career_code = EXCLUDED.career_code
                    """,
                    userId,
                    demoUser.googleId() + "@fi.uba.ar",
                    demoUser.firstName(),
                    demoUser.lastName());

            db.update("DELETE FROM academic_subject_courses WHERE user_id = ?", userId);
            db.update("""
                    INSERT INTO academic_subject_courses
                        (user_id, career_code, plan_code, subject_code, state)
                    SELECT ?, '036', '2023', subject_code, state
                    FROM (VALUES
                        ('CB002', 'IN_PROGRESS'),
                        ('CB100', 'IN_PROGRESS'),
                        ('TB021', 'COMPLETED'),
                        ('TB022', 'COMPLETED')
                    ) AS subjects(subject_code, state)
                    WHERE EXISTS (
                        SELECT 1 FROM academic_subjects
                        WHERE career_code = '036' AND plan_code = '2023'
                          AND code = subject_code
                    )
                    """, userId);
            db.update("DELETE FROM interests WHERE user_id = ?", userId);
            for (String interest : demoUser.interests()) {
                db.update("""
                        INSERT INTO interests (user_id, interest)
                        VALUES (?, ?)
                        ON CONFLICT (user_id, interest) DO NOTHING
                        """, userId, interest);
            }

            db.update("DELETE FROM preferences WHERE user_id = ?", userId);
            db.update("""
                    INSERT INTO preferences (user_id, campus, shift)
                    VALUES (?, ?, ?)
                    ON CONFLICT (user_id) DO UPDATE SET campus = EXCLUDED.campus, shift = EXCLUDED.shift
                    """, userId, demoUser.campus(), demoUser.shift());
        }
    }

    private record DemoUser(String googleId, String firstName, String lastName, List<String> interests, String campus, String shift) {}
}
