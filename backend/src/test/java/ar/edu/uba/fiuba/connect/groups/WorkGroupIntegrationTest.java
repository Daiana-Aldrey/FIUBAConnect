package ar.edu.uba.fiuba.connect.groups;

import ar.edu.uba.fiuba.connect.storage.StorageService;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oidcLogin;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@Testcontainers
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class WorkGroupIntegrationTest {
    @Container static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:17-alpine");
    @DynamicPropertySource static void database(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", postgres::getJdbcUrl);
        registry.add("spring.datasource.username", postgres::getUsername);
        registry.add("spring.datasource.password", postgres::getPassword);
    }
    @MockitoBean StorageService storage;
    @Autowired JdbcTemplate db;
    @Autowired MockMvc mvc;

    @Test void anotherStudentFindsThePublishedGroupOnlyInItsSection() throws Exception {
        long subject = subject();
        long section = section(subject, "01", 2026);
        long other = section(subject, "02", 2026);
        db.update("INSERT INTO users (google_id,onboarding_completed) VALUES ('owner',true), ('reader',true)");
        mvc.perform(post("/work-groups").with(oidcLogin().idToken(t -> t.subject("owner"))).with(csrf())
                .contentType("application/json").content(publication(subject, section)))
            .andExpect(status().isCreated()).andExpect(jsonPath("$.mine").value(true));
        mvc.perform(get("/work-groups").param("subjectId", "" + subject).param("sectionId", "" + section)
                .with(oidcLogin().idToken(t -> t.subject("reader"))))
            .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(1))
            .andExpect(jsonPath("$[0].name").value("Grupo de práctica"))
            .andExpect(jsonPath("$[0].availability").value("Jueves por la tarde"))
            .andExpect(jsonPath("$[0].mine").value(false));
        mvc.perform(get("/work-groups").param("subjectId", "" + subject).param("sectionId", "" + other)
                .with(oidcLogin().idToken(t -> t.subject("reader"))))
            .andExpect(status().isOk()).andExpect(jsonPath("$").isEmpty());
        db.update("UPDATE work_groups SET accepting_requests=false WHERE section_id=?", section);
        mvc.perform(get("/work-groups").param("subjectId", "" + subject).param("sectionId", "" + section)
                .with(oidcLogin().idToken(t -> t.subject("reader"))))
            .andExpect(status().isOk()).andExpect(jsonPath("$").isEmpty());
    }

    @Test void rejectsInvalidPublicationAndRequiresSessionAndCsrf() throws Exception {
        long subject = subject();
        long section = section(subject, "01", 2026);
        db.update("INSERT INTO users (google_id,onboarding_completed) VALUES ('owner',true)");
        var session = oidcLogin().idToken(t -> t.subject("owner"));
        mvc.perform(get("/work-groups").param("subjectId", "" + subject).param("sectionId", "" + section))
            .andExpect(status().isUnauthorized());
        mvc.perform(post("/work-groups").with(session).contentType("application/json").content(publication(subject, section)))
            .andExpect(status().isForbidden());
        mvc.perform(post("/work-groups").with(session).with(csrf()).contentType("application/json")
                .content(publication(Long.MAX_VALUE, section)))
            .andExpect(status().isNotFound());
        mvc.perform(post("/work-groups").with(session).with(csrf()).contentType("application/json")
                .content(publication(subject, section).replace("Grupo de práctica", " ")))
            .andExpect(status().isBadRequest());
        org.junit.jupiter.api.Assertions.assertEquals(0, db.queryForObject("SELECT count(*) FROM work_groups", Integer.class));
    }

    private String publication(long subject, long section) {
        return """
            {"subjectId":%d,"sectionId":%d,"name":"Grupo de práctica","proposal":"Resolver guías",
             "availability":"Jueves por la tarde"}
            """.formatted(subject, section);
    }

    private long subject() {
        db.update("INSERT INTO academic_plans (career_code,code,name) VALUES ('036','review-test','Plan test')");
        return db.queryForObject("INSERT INTO academic_subjects (career_code,plan_code,code,name) VALUES ('036','review-test','REV','Materia de prueba') RETURNING id", Long.class);
    }
    private long section(long subject, String code, int year) {
        db.update("INSERT INTO academic_periods (year,semester,start_date,end_date) VALUES (?,1,make_date(?,3,1),make_date(?,7,1)) ON CONFLICT (year,semester) DO NOTHING", year,year,year);
        return db.queryForObject("INSERT INTO course_sections (subject_id,academic_period_id,course_code,campus,modality) SELECT ?,id,?,'PASEO_COLON','PRESENCIAL' FROM academic_periods WHERE year=? AND semester=1 RETURNING id", Long.class, subject,code,year);
    }
}
