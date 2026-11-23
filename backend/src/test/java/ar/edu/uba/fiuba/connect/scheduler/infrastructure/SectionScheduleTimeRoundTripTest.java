package ar.edu.uba.fiuba.connect.scheduler.infrastructure;

import ar.edu.uba.fiuba.connect.scheduler.application.service.OfferParserService;
import ar.edu.uba.fiuba.connect.scheduler.domain.AcademicPeriod;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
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

import java.sql.Time;
import java.util.List;
import java.util.TimeZone;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Regresión: los horarios de cursada son hora de pared (LocalTime / TIME) y deben
 * quedar en la base exactamente como vienen de la oferta, sin importar la zona
 * horaria de la JVM. Antes, hibernate.jdbc.time_zone=UTC los corría +3h (19:00 -> 22:00).
 */
@Testcontainers
@SpringBootTest
@ActiveProfiles("test")
@Transactional
class SectionScheduleTimeRoundTripTest {

    @Container static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:17-alpine");

    @DynamicPropertySource static void database(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", postgres::getJdbcUrl);
        registry.add("spring.datasource.username", postgres::getUsername);
        registry.add("spring.datasource.password", postgres::getPassword);
    }

    private static TimeZone originalZone;

    // Se fija antes de que arranque el contexto de Spring: reproduce una JVM en Argentina.
    @BeforeAll static void useArgentinaZone() {
        originalZone = TimeZone.getDefault();
        TimeZone.setDefault(TimeZone.getTimeZone("America/Argentina/Buenos_Aires"));
    }

    @AfterAll static void restoreZone() {
        TimeZone.setDefault(originalZone);
    }

    @Autowired JdbcTemplate db;
    @Autowired EntityManager em;
    @Autowired OfferParserService offerParserService;
    @Autowired AcademicPeriodRepository periodRepository;

    @Test void storesScheduleWallClockTimeUnchanged() {
        db.update("INSERT INTO academic_plans (career_code,code,name) VALUES ('036','tz-test','Plan tz')");
        db.update("INSERT INTO academic_subjects (career_code,plan_code,code,name) VALUES ('036','tz-test','TZ001','Materia tz')");
        db.update("INSERT INTO academic_periods (year,semester,start_date,end_date) VALUES (2098,1,make_date(2098,3,1),make_date(2098,7,1))");
        AcademicPeriod period = periodRepository.findByYearAndSemester(2098, 1).orElseThrow();

        int ingested = offerParserService.parseAndIngestText("""
                TZ001 Materia tz
                Comisión Curso 01 - Docente Prueba
                Cupo: 30
                Miércoles 19:00-22:00 (Teórica)
                Jueves 19:00-22:00 (Práctica)
                """, period, "036", "tz-test");
        assertThat(ingested).isEqualTo(1);
        em.flush();

        // Lectura por JDBC crudo (la misma vía que usa ReviewsService).
        List<String> stored = db.query(
                "SELECT ss.start_time, ss.end_time FROM section_schedules ss "
                        + "JOIN course_sections cs ON cs.id = ss.section_id "
                        + "WHERE cs.academic_period_id = ? ORDER BY ss.day_of_week",
                (rs, i) -> {
                    Time start = rs.getTime(1);
                    Time end = rs.getTime(2);
                    return start.toLocalTime() + "-" + end.toLocalTime();
                }, period.getId());
        assertThat(stored).containsExactly("19:00-22:00", "19:00-22:00");

        // Lectura por la propia base, sin ninguna conversión de driver.
        List<String> raw = db.queryForList(
                "SELECT to_char(ss.start_time,'HH24:MI') || '-' || to_char(ss.end_time,'HH24:MI') FROM section_schedules ss "
                        + "JOIN course_sections cs ON cs.id = ss.section_id WHERE cs.academic_period_id = ?",
                String.class, period.getId());
        assertThat(raw).containsOnly("19:00-22:00");
    }
}
