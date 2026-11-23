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
        enrollInProgress(subject, "owner", "reader");
        mvc.perform(post("/work-groups").with(oidcLogin().idToken(t -> t.subject("owner"))).with(csrf())
                .contentType("application/json").content(publication(subject, section)))
            .andExpect(status().isCreated()).andExpect(jsonPath("$.mine").value(true));
        mvc.perform(get("/work-groups").param("subjectId", "" + subject).param("sectionId", "" + section)
                .with(oidcLogin().idToken(t -> t.subject("reader"))))
            .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(1))
            .andExpect(jsonPath("$[0].proposal").value("Resolver guías"))
            .andExpect(jsonPath("$[0].availability").value("Jueves por la tarde"))
            .andExpect(jsonPath("$[0].mine").value(false))
            .andExpect(jsonPath("$[0].members.length()").value(1))
            .andExpect(jsonPath("$[0].members[0].userId").value(
                db.queryForObject("SELECT id FROM users WHERE google_id='owner'", Long.class)));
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
        enrollInProgress(subject, "owner");
        var session = oidcLogin().idToken(t -> t.subject("owner"));
        mvc.perform(get("/work-groups").param("subjectId", "" + subject).param("sectionId", "" + section))
            .andExpect(status().isUnauthorized());
        mvc.perform(post("/work-groups").with(session).contentType("application/json").content(publication(subject, section)))
            .andExpect(status().isForbidden());
        mvc.perform(post("/work-groups").with(session).with(csrf()).contentType("application/json")
                .content(publication(Long.MAX_VALUE, section)))
            .andExpect(status().isNotFound());
        mvc.perform(post("/work-groups").with(session).with(csrf()).contentType("application/json")
                .content(publication(subject, section).replace("Resolver guías", " ")))
            .andExpect(status().isBadRequest());
        org.junit.jupiter.api.Assertions.assertEquals(0, db.queryForObject("SELECT count(*) FROM work_groups", Integer.class));
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.CsvSource({"accept,ACCEPTED,reject", "reject,REJECTED,accept"})
    void onlyOwnerCanResolveAndDecisionIsFinal(String action, String status, String opposite) throws Exception {
        long group = openGroup();
        db.update("INSERT INTO section_professors (section_id,professor) SELECT section_id,? FROM work_groups WHERE id=?",
            "Buchwald Martin (Profesor/a Adjunto/a)", group);
        var applicant = oidcLogin().idToken(t -> t.subject("applicant"));
        var owner = oidcLogin().idToken(t -> t.subject("owner"));
        var outsider = oidcLogin().idToken(t -> t.subject("outsider"));
        String submit = "/work-groups/" + group + "/requests";
        mvc.perform(post(submit).with(applicant).with(csrf())).andExpect(status().isCreated())
            .andExpect(jsonPath("$.status").value("PENDING"));
        mvc.perform(post(submit).with(applicant).with(csrf())).andExpect(status().isConflict());
        long request = db.queryForObject("SELECT id FROM work_group_join_requests WHERE group_id=?", Long.class, group);
        String decision = "/work-groups/requests/" + request + "/";
        mvc.perform(get("/work-groups/requests").with(outsider)).andExpect(jsonPath("$.sent").isEmpty())
            .andExpect(jsonPath("$.received").isEmpty());
        mvc.perform(get("/work-groups/requests").with(owner)).andExpect(jsonPath("$.received[0].id").value(request))
            .andExpect(jsonPath("$.received[0].course.commission").value("01"))
            .andExpect(jsonPath("$.received[0].course.professors[0]").value("Buchwald Martin (Profesor/a Adjunto/a)"));
        mvc.perform(post(decision + action).with(outsider).with(csrf())).andExpect(status().isNotFound());
        mvc.perform(post(decision + action).with(owner)).andExpect(status().isForbidden());
        mvc.perform(post(decision + action).with(owner).with(csrf())).andExpect(status().isNoContent());
        mvc.perform(post(decision + opposite).with(owner).with(csrf())).andExpect(status().isConflict());
        mvc.perform(post(submit).with(applicant).with(csrf())).andExpect(status().isConflict());
        mvc.perform(get("/work-groups/requests").with(applicant)).andExpect(jsonPath("$.sent.length()").value(1))
            .andExpect(jsonPath("$.sent[0].course.subject").value("Materia de prueba"))
            .andExpect(jsonPath("$.sent[0].course.year").value(2026))
            .andExpect(jsonPath("$.sent[0].course.semester").value(1))
            .andExpect(jsonPath("$.sent[0].status").value(status)).andExpect(jsonPath("$.received").isEmpty());
    }

    @Test void rejectsOwnClosedAndUnknownGroupAndRequiresSessionCsrfAndCompletedProfile() throws Exception {
        long group = openGroup();
        String submit = "/work-groups/" + group + "/requests";
        var applicant = oidcLogin().idToken(t -> t.subject("applicant"));
        mvc.perform(post(submit).with(csrf())).andExpect(status().isUnauthorized());
        mvc.perform(post(submit).with(applicant)).andExpect(status().isForbidden());
        mvc.perform(post(submit).with(oidcLogin().idToken(t -> t.subject("pending"))).with(csrf()))
            .andExpect(status().isForbidden());
        mvc.perform(post(submit).with(oidcLogin().idToken(t -> t.subject("owner"))).with(csrf()))
            .andExpect(status().isConflict());
        db.update("UPDATE work_groups SET accepting_requests=false WHERE id=?", group);
        mvc.perform(post(submit).with(applicant).with(csrf())).andExpect(status().isConflict());
        mvc.perform(post("/work-groups/9223372036854775807/requests").with(applicant).with(csrf()))
            .andExpect(status().isNotFound());
        org.junit.jupiter.api.Assertions.assertEquals(0, db.queryForObject(
            "SELECT count(*) FROM work_group_join_requests WHERE group_id=?", Integer.class, group));
    }

    @Test void lastSeatIsConsumedOnlyOnce() throws Exception {
        long group = openGroup();
        String url = "/work-groups/" + group + "/requests";
        var owner = oidcLogin().idToken(t -> t.subject("owner"));
        for (String user : new String[]{"applicant", "outsider"}) {
            mvc.perform(post(url).with(oidcLogin().idToken(t -> t.subject(user))).with(csrf())).andExpect(status().isCreated());
        }
        var ids = db.queryForList("SELECT id FROM work_group_join_requests WHERE group_id=? ORDER BY id", Long.class, group);
        mvc.perform(post("/work-groups/requests/" + ids.get(0) + "/accept").with(owner).with(csrf())).andExpect(status().isNoContent());
        mvc.perform(post("/work-groups/requests/" + ids.get(1) + "/accept").with(owner).with(csrf())).andExpect(status().isConflict());
        db.update("INSERT INTO users (google_id,onboarding_completed) VALUES ('late', true)");
        long sectionId = db.queryForObject("SELECT section_id FROM work_groups WHERE id=?", Long.class, group);
        long subjectId = db.queryForObject("SELECT subject_id FROM course_sections WHERE id=?", Long.class, sectionId);
        enrollInProgress(subjectId, "late", "applicant", "outsider");
        String listing = "/work-groups?subjectId=" + subjectId + "&sectionId=" + sectionId;
        mvc.perform(get(listing).with(oidcLogin().idToken(t -> t.subject("late"))))
            .andExpect(status().isOk()).andExpect(jsonPath("$").isEmpty());
        for (String participant : new String[]{"owner", "applicant", "outsider"}) {
            mvc.perform(get(listing).with(oidcLogin().idToken(t -> t.subject(participant))))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].id").value(group));
        }
        mvc.perform(post(url).with(oidcLogin().idToken(t -> t.subject("late"))).with(csrf())).andExpect(status().isConflict());
        mvc.perform(get("/work-groups/requests").with(owner)).andExpect(jsonPath("$.received[0].full").value(true));
        mvc.perform(post("/work-groups/requests/" + ids.get(1) + "/reject").with(owner).with(csrf())).andExpect(status().isNoContent());
        org.junit.jupiter.api.Assertions.assertEquals(3, db.queryForObject("SELECT member_count FROM work_groups WHERE id=?", Integer.class, group));
    }

    @Test void onlyTheOwnerCanCompleteAndListTheirPublication() throws Exception {
        long group = openGroup();
        var owner = oidcLogin().idToken(t -> t.subject("owner"));
        var other = oidcLogin().idToken(t -> t.subject("outsider"));
        String url = "/work-groups/" + group + "/complete";
        mvc.perform(post(url).with(other).with(csrf())).andExpect(status().isNotFound());
        mvc.perform(post(url).with(owner)).andExpect(status().isForbidden());
        mvc.perform(post(url).with(owner).with(csrf())).andExpect(status().isNoContent());
        mvc.perform(post(url).with(owner).with(csrf())).andExpect(status().isNoContent());
        mvc.perform(get("/work-groups/mine").with(other)).andExpect(jsonPath("$").isEmpty());
        mvc.perform(get("/work-groups/mine").with(owner)).andExpect(jsonPath("$[0].id").value(group))
            .andExpect(jsonPath("$[0].subject").value("Materia de prueba"))
            .andExpect(jsonPath("$[0].memberCount").value(3));
        mvc.perform(post("/work-groups/" + group + "/requests").with(other).with(csrf())).andExpect(status().isConflict());
    }

    @Test void restrictsSubjectsListingAndPublishingToInProgressSubjects() throws Exception {
        long inProgressSubject = subject();
        long inProgressSection = section(inProgressSubject, "01", 2026);
        long completedSubject = db.queryForObject(
            "INSERT INTO academic_subjects (career_code,plan_code,code,name) VALUES ('036','review-test','COMP','Materia finalizada') RETURNING id",
            Long.class);
        long completedSection = section(completedSubject, "01", 2026);

        db.update("INSERT INTO users (google_id,onboarding_completed) VALUES ('student-wg',true)");
        enrollInProgress(inProgressSubject, "student-wg");
        db.update("""
            INSERT INTO academic_subject_courses (user_id, career_code, plan_code, subject_code, state)
            SELECT id, '036', 'review-test', 'COMP', 'COMPLETED' FROM users WHERE google_id = 'student-wg'
            """);

        var session = oidcLogin().idToken(t -> t.subject("student-wg"));
        mvc.perform(get("/work-groups/subjects").with(session))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.length()").value(1))
            .andExpect(jsonPath("$[0].id").value(inProgressSubject));

        mvc.perform(get("/work-groups").param("subjectId", "" + completedSubject).param("sectionId", "" + completedSection).with(session))
            .andExpect(status().isForbidden());

        mvc.perform(post("/work-groups").with(session).with(csrf())
                .contentType("application/json").content(publication(completedSubject, completedSection)))
            .andExpect(status().isForbidden());
    }

    private long openGroup() throws Exception {
        long subject = subject();
        long section = section(subject, "01", 2026);
        db.update("INSERT INTO users (google_id,onboarding_completed) VALUES ('owner',true),('applicant',true),('outsider',true),('pending',false)");
        enrollInProgress(subject, "owner", "applicant", "outsider");
        mvc.perform(post("/work-groups").with(oidcLogin().idToken(t -> t.subject("owner"))).with(csrf())
            .contentType("application/json").content(publication(subject, section))).andExpect(status().isCreated());
        return db.queryForObject("SELECT id FROM work_groups WHERE section_id=?", Long.class, section);
    }

    private void enrollInProgress(long subjectId, String... googleIds) {
        for (String googleId : googleIds) {
            db.update("""
                INSERT INTO academic_subject_courses (user_id, career_code, plan_code, subject_code, state)
                SELECT u.id, s.career_code, s.plan_code, s.code, 'IN_PROGRESS'
                FROM users u, academic_subjects s
                WHERE u.google_id = ? AND s.id = ?
                ON CONFLICT (user_id, career_code, plan_code, subject_code) DO UPDATE SET state = 'IN_PROGRESS'
                """, googleId, subjectId);
        }
    }

    private String publication(long subject, long section) {
        return """
            {"subjectId":%d,"sectionId":%d,"memberCount":2,"capacity":3,"proposal":"Resolver guías",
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
