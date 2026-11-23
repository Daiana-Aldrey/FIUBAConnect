package ar.edu.uba.fiuba.connect.reviews;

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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@Testcontainers
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class ReviewsIntegrationTest {
    @Container static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:17-alpine");
    @DynamicPropertySource static void database(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", postgres::getJdbcUrl);
        registry.add("spring.datasource.username", postgres::getUsername);
        registry.add("spring.datasource.password", postgres::getPassword);
    }
    @Autowired JdbcTemplate db;
    @Autowired MockMvc mvc;

    @Test void requiresSession() throws Exception {
        mvc.perform(get("/reviews/subjects")).andExpect(status().isUnauthorized());
    }

    @Test void includesHistoricalPeriodsWithoutMixingSections() throws Exception {
        long subject = subject();
        long recent = section(subject, "01", 2026);
        long old = section(subject, "01", 2000);
        long other = section(subject, "02", 2026);
        long user = db.queryForObject("INSERT INTO users (google_id) VALUES ('review-test') RETURNING id", Long.class);
        db.update("INSERT INTO personal_data (user_id,institutional_email,first_name,last_name) VALUES (?,'private@fi.uba.ar','NombrePrivado','ApellidoPrivado')", user);
        review(recent, 5, "Actual", user);
        review(old, 3, "Anterior", null);
        review(other, 1, "Otra comisión", null);
        db.update("UPDATE section_reviews SET created_at='2099-01-01T00:00:00Z' WHERE section_id=?", old);
        mvc.perform(get("/reviews").param("subjectId", "" + subject).param("sectionId", "" + recent).param("size", "1").with(oidcLogin()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.summary.count").value(2))
            .andExpect(jsonPath("$.summary.rating").value(4.0))
            .andExpect(jsonPath("$.reviews.length()").value(1))
            .andExpect(jsonPath("$.reviews[0].comment").value("Actual"))
            .andExpect(jsonPath("$.reviews[0].author").value("NombrePrivado A."))
            .andExpect(jsonPath("$.oldReviews.length()").value(1))
            .andExpect(jsonPath("$.oldReviews[0].comment").value("Anterior"))
            .andExpect(jsonPath("$.oldReviews[0].old").value(true))
            .andExpect(jsonPath("$.official").doesNotExist())
            .andExpect(content().string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("private@"))));
        mvc.perform(get("/reviews").param("subjectId", "" + subject).param("sectionId", "" + old).param("page", "1").param("size", "1").with(oidcLogin()))
            .andExpect(jsonPath("$.reviews[0].comment").value("Anterior"))
            .andExpect(jsonPath("$.reviews[0].old").value(true))
            .andExpect(jsonPath("$.summary.count").value(2))
            .andExpect(jsonPath("$.summary.rating").value(4.0));
    }

    @Test void supportsRatingSortAndEmptyResults() throws Exception {
        long subject = subject();
        long recent = section(subject, "01", 2026);
        long old = section(subject, "01", 2000);
        db.update("INSERT INTO section_professors (section_id,professor) VALUES (?, ?)", recent, "Acero");
        db.update("INSERT INTO section_schedules (section_id,day_of_week,start_time,end_time,class_type) VALUES (?,'MAR','14:00','18:00','TEORICA')", recent);
        review(recent, 2, "Reciente", null);
        review(recent, 5, "Mejor valorada", null);
        review(old, 1, "Otro período", null);
        long other = section(subject, "02", 2026);
        mvc.perform(get("/reviews").param("subjectId", "" + subject).param("sectionId", "" + recent).param("sort", "rating").with(oidcLogin()))
            .andExpect(status().isOk()).andExpect(jsonPath("$.reviews[0].comment").value("Mejor valorada"));
        mvc.perform(get("/reviews").param("subjectId", "" + subject).param("sectionId", "" + other).with(oidcLogin()))
            .andExpect(jsonPath("$.summary.count").value(0)).andExpect(jsonPath("$.summary.rating").doesNotExist())
            .andExpect(jsonPath("$.official").doesNotExist()).andExpect(jsonPath("$.reviews").isEmpty());
        mvc.perform(get("/reviews/subjects/{id}/sections", subject).with(oidcLogin()))
            .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(2))
            .andExpect(jsonPath("$[0].id").value(recent))
            .andExpect(jsonPath("$[0].code").value("01"))
            .andExpect(jsonPath("$[0].period.year").value(2026))
            .andExpect(jsonPath("$[0].professors[0]").value("Acero"))
            .andExpect(jsonPath("$[0].schedules[0].day").value("MAR"))
            .andExpect(jsonPath("$[0].schedules[0].start").value("14:00"))
            .andExpect(jsonPath("$[0].schedules[0].end").value("18:00"))
            .andExpect(jsonPath("$[0].reviewCount").value(3))
            .andExpect(jsonPath("$[0].rating").value(org.hamcrest.Matchers.closeTo(8.0 / 3.0, 0.01)))
            .andExpect(jsonPath("$[1].professors").isEmpty())
            .andExpect(jsonPath("$[1].reviewCount").value(0))
            .andExpect(jsonPath("$[1].rating").doesNotExist());
    }

    @Test void validatesPaginationSortAndSubjectSectionPair() throws Exception {
        long subject = subject(); long recent = section(subject, "01", 2026);
        mvc.perform(get("/reviews").param("subjectId", "" + subject).param("sectionId", "" + recent).param("size", "1000").with(oidcLogin())).andExpect(status().isBadRequest());
        mvc.perform(get("/reviews").param("subjectId", "" + subject).param("sectionId", "" + recent).param("sort", "unknown").with(oidcLogin())).andExpect(status().isBadRequest());
        mvc.perform(get("/reviews").param("subjectId", "" + subject).param("sectionId", "9223372036854775807").with(oidcLogin())).andExpect(status().isNotFound());
    }

    @Test void publishesWithSessionAuthorAndRejectsDuplicates() throws Exception {
        long subject = subject();
        long section = section(subject, "02", 2000);
        db.update("INSERT INTO section_professors (section_id,professor) VALUES (?, 'Agurre (Ayudante)'), (?, 'Buchwald (Profesor Titular)')", section, section);
        long author = db.queryForObject("INSERT INTO users (google_id) VALUES ('writer') RETURNING id", Long.class);
        String body = "{\"subjectId\":" + subject + ",\"sectionId\":" + section + ",\"rating\":4,\"comment\":\" Buena cursada \"}";
        mvc.perform(post("/reviews").with(oidcLogin().idToken(token -> token.subject("writer"))).with(csrf())
            .contentType("application/json").content(body)).andExpect(status().isCreated());
        org.junit.jupiter.api.Assertions.assertEquals(author, db.queryForObject("SELECT author_id FROM section_reviews WHERE section_id=?", Long.class, section));
        org.junit.jupiter.api.Assertions.assertEquals("Buena cursada", db.queryForObject("SELECT comment FROM section_reviews WHERE section_id=?", String.class, section));
        org.junit.jupiter.api.Assertions.assertEquals("Buchwald - Comisión 02", db.queryForObject(
            "SELECT metadata->>'target_title' FROM activity_log WHERE user_id=? AND action_type='REVIEW_PUBLISHED' AND target_type='SECTION_REVIEW'",
            String.class, author));
        mvc.perform(post("/reviews").with(oidcLogin().idToken(token -> token.subject("writer"))).with(csrf())
            .contentType("application/json").content(body)).andExpect(status().isConflict());
        org.junit.jupiter.api.Assertions.assertEquals(1, db.queryForObject("SELECT count(*) FROM section_reviews WHERE section_id=?", Integer.class, section));
    }

    @Test void publishingRequiresSessionCsrfAndValidInput() throws Exception {
        long subject = subject(); long section = section(subject, "01", 2000);
        db.update("INSERT INTO users (google_id) VALUES ('writer')");
        String body = "{\"subjectId\":" + subject + ",\"sectionId\":" + section + ",\"rating\":4,\"comment\":\"Buena cursada\"}";
        mvc.perform(post("/reviews").with(csrf()).contentType("application/json").content(body)).andExpect(status().isUnauthorized());
        mvc.perform(post("/reviews").with(oidcLogin()).contentType("application/json").content(body)).andExpect(status().isForbidden());
        for (String invalid : new String[] { body.replace("\"rating\":4", "\"rating\":6"),
                body.replace("Buena cursada", "a".repeat(3001)), body.replace("\"subjectId\":" + subject, "\"subjectId\":9223372036854775807") }) {
            mvc.perform(post("/reviews").with(oidcLogin().idToken(token -> token.subject("writer"))).with(csrf())
                .contentType("application/json").content(invalid)).andExpect(status().isBadRequest());
        }
        org.junit.jupiter.api.Assertions.assertEquals(0, db.queryForObject("SELECT count(*) FROM section_reviews WHERE section_id=?", Integer.class, section));
    }

    @Test void listsActualHistoricalPeriodsAndExcludesFutureCourses() throws Exception {
        long subject = subject(); long old = section(subject, "01", 2000);
        section(subject, "01", 1999); long future = section(subject, "01", 2099);
        section(subject, "02", 2000);
        mvc.perform(get("/reviews/subjects/{subject}/sections/{section}/periods", subject, future).with(oidcLogin()))
            .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(2))
            .andExpect(jsonPath("$[0].sectionId").value(old))
            .andExpect(jsonPath("$[0].period.year").value(2000));
        db.update("INSERT INTO users (google_id) VALUES ('writer')");
        mvc.perform(post("/reviews").with(oidcLogin().idToken(token -> token.subject("writer"))).with(csrf())
            .contentType("application/json").content("{\"subjectId\":" + subject + ",\"sectionId\":" + future + ",\"rating\":4,\"comment\":\"Experiencia\"}"))
            .andExpect(status().isBadRequest());
    }

    @Test void publishesWithoutCommentAndWithBlankComment() throws Exception {
        long subject = subject();
        long section = section(subject, "01", 2000);
        db.update("INSERT INTO users (google_id) VALUES ('no-comment'),('blank-comment')");
        String body = "{\"subjectId\":" + subject + ",\"sectionId\":" + section + ",\"rating\":4}";
        mvc.perform(post("/reviews").with(oidcLogin().idToken(token -> token.subject("no-comment"))).with(csrf())
            .contentType("application/json").content(body)).andExpect(status().isCreated());
        mvc.perform(post("/reviews").with(oidcLogin().idToken(token -> token.subject("blank-comment"))).with(csrf())
            .contentType("application/json").content(body.replace("}", ",\"comment\":\"   \"}"))).andExpect(status().isCreated());
        org.junit.jupiter.api.Assertions.assertEquals(2, db.queryForObject("SELECT count(*) FROM section_reviews WHERE section_id=? AND comment=''", Integer.class, section));
    }

    @Test void marksOnlyOwnReviewsAndReturnsIndividualRatings() throws Exception {
        long subject = subject(); long section = section(subject, "01", 2000);
        long owner = db.queryForObject("INSERT INTO users (google_id) VALUES ('owner') RETURNING id", Long.class);
        review(section, 4, "Mía", owner);
        mvc.perform(get("/reviews").param("subjectId", "" + subject).param("sectionId", "" + section)
            .with(oidcLogin().idToken(token -> token.subject("owner"))))
            .andExpect(status().isOk()).andExpect(jsonPath("$.reviews[0].mine").value(true))
            .andExpect(jsonPath("$.reviews[0].explanations").value(4))
            .andExpect(jsonPath("$.reviews[0].material").doesNotExist());
        mvc.perform(get("/reviews").param("subjectId", "" + subject).param("sectionId", "" + section)
            .with(oidcLogin().idToken(token -> token.subject("stranger"))))
            .andExpect(jsonPath("$.reviews[0].mine").value(false));
        db.update("UPDATE section_reviews SET author_id=NULL WHERE section_id=?", section);
        mvc.perform(get("/reviews").param("subjectId", "" + subject).param("sectionId", "" + section)
            .with(oidcLogin().idToken(token -> token.subject("owner"))))
            .andExpect(jsonPath("$.reviews[0].mine").value(false));
    }

    @Test void ownerCanEditRatingsAndClearCommentWithoutChangingCourseOrDate() throws Exception {
        long subject = subject(); long section = section(subject, "01", 2000);
        long owner = db.queryForObject("INSERT INTO users (google_id) VALUES ('owner') RETURNING id", Long.class);
        review(section, 4, "Original", owner);
        long id = db.queryForObject("SELECT id FROM section_reviews WHERE section_id=?", Long.class, section);
        var createdAt = db.queryForObject("SELECT created_at FROM section_reviews WHERE id=?", java.time.OffsetDateTime.class, id);
        mvc.perform(put("/reviews/{id}", id).with(oidcLogin().idToken(token -> token.subject("owner"))).with(csrf())
            .contentType("application/json").content("{\"rating\":5,\"material\":3,\"comment\":\"   \"}"))
            .andExpect(status().isNoContent());
        org.junit.jupiter.api.Assertions.assertEquals(section, db.queryForObject("SELECT section_id FROM section_reviews WHERE id=?", Long.class, id));
        org.junit.jupiter.api.Assertions.assertEquals(owner, db.queryForObject("SELECT author_id FROM section_reviews WHERE id=?", Long.class, id));
        org.junit.jupiter.api.Assertions.assertEquals(createdAt, db.queryForObject("SELECT created_at FROM section_reviews WHERE id=?", java.time.OffsetDateTime.class, id));
        org.junit.jupiter.api.Assertions.assertEquals(1, db.queryForObject("SELECT count(*) FROM section_reviews WHERE section_id=?", Integer.class, section));
        mvc.perform(get("/reviews").param("subjectId", "" + subject).param("sectionId", "" + section)
            .with(oidcLogin().idToken(token -> token.subject("owner"))))
            .andExpect(jsonPath("$.summary.rating").value(5.0))
            .andExpect(jsonPath("$.summary.material").value(3.0))
            .andExpect(jsonPath("$.summary.explanations").doesNotExist())
            .andExpect(jsonPath("$.reviews[0].comment").value(""));
    }

    @Test void editingRequiresOwnerSessionCsrfAndValidValues() throws Exception {
        long subject = subject(); long section = section(subject, "01", 2000);
        long owner = db.queryForObject("INSERT INTO users (google_id) VALUES ('owner') RETURNING id", Long.class);
        db.update("INSERT INTO users (google_id) VALUES ('stranger')");
        review(section, 4, "Original", owner);
        long id = db.queryForObject("SELECT id FROM section_reviews WHERE section_id=?", Long.class, section);
        String valid = "{\"rating\":5,\"comment\":\"Cambio\"}";
        mvc.perform(put("/reviews/{id}", id).with(csrf()).contentType("application/json").content(valid)).andExpect(status().isUnauthorized());
        mvc.perform(put("/reviews/{id}", id).with(oidcLogin().idToken(token -> token.subject("owner")))
            .contentType("application/json").content(valid)).andExpect(status().isForbidden());
        mvc.perform(put("/reviews/{id}", id).with(oidcLogin().idToken(token -> token.subject("stranger"))).with(csrf())
            .contentType("application/json").content(valid)).andExpect(status().isNotFound());
        mvc.perform(put("/reviews/{id}", Long.MAX_VALUE).with(oidcLogin().idToken(token -> token.subject("owner"))).with(csrf())
            .contentType("application/json").content(valid)).andExpect(status().isNotFound());
        for (String invalid : new String[] { "{}", valid.replace("5", "0"), valid.replace("Cambio", "a".repeat(3001)), "{\"rating\":4,\"material\":6}" }) {
            mvc.perform(put("/reviews/{id}", id).with(oidcLogin().idToken(token -> token.subject("owner"))).with(csrf())
                .contentType("application/json").content(invalid)).andExpect(status().isBadRequest());
        }
        org.junit.jupiter.api.Assertions.assertEquals("Original", db.queryForObject("SELECT comment FROM section_reviews WHERE id=?", String.class, id));
        org.junit.jupiter.api.Assertions.assertEquals(4, db.queryForObject("SELECT rating FROM section_reviews WHERE id=?", Integer.class, id));
    }

    @Test void ownerCanDeleteAndPublishAgainAndSummaryIsRecalculated() throws Exception {
        long subject = subject(); long section = section(subject, "01", 2000);
        long owner = db.queryForObject("INSERT INTO users (google_id) VALUES ('owner') RETURNING id", Long.class);
        review(section, 5, "Mía", owner); review(section, 1, "Otra", null);
        long id = db.queryForObject("SELECT id FROM section_reviews WHERE section_id=? AND author_id=?", Long.class, section, owner);
        mvc.perform(delete("/reviews/{id}", id).with(oidcLogin().idToken(token -> token.subject("owner"))).with(csrf()))
            .andExpect(status().isNoContent());
        mvc.perform(get("/reviews").param("subjectId", "" + subject).param("sectionId", "" + section).with(oidcLogin()))
            .andExpect(jsonPath("$.summary.count").value(1)).andExpect(jsonPath("$.summary.rating").value(1.0))
            .andExpect(jsonPath("$.reviews[0].comment").value("Otra"));
        mvc.perform(post("/reviews").with(oidcLogin().idToken(token -> token.subject("owner"))).with(csrf())
            .contentType("application/json").content("{\"subjectId\":" + subject + ",\"sectionId\":" + section + ",\"rating\":4}"))
            .andExpect(status().isCreated());
        long replacement = db.queryForObject("SELECT id FROM section_reviews WHERE section_id=? AND author_id=?", Long.class, section, owner);
        org.junit.jupiter.api.Assertions.assertNotEquals(id, replacement);
    }

    @Test void deletionRequiresOwnerSessionAndCsrf() throws Exception {
        long subject = subject(); long section = section(subject, "01", 2000);
        long owner = db.queryForObject("INSERT INTO users (google_id) VALUES ('owner') RETURNING id", Long.class);
        db.update("INSERT INTO users (google_id) VALUES ('stranger')");
        review(section, 4, "Conservar", owner);
        long id = db.queryForObject("SELECT id FROM section_reviews WHERE section_id=?", Long.class, section);
        mvc.perform(delete("/reviews/{id}", id).with(csrf())).andExpect(status().isUnauthorized());
        mvc.perform(delete("/reviews/{id}", id).with(oidcLogin().idToken(token -> token.subject("owner"))))
            .andExpect(status().isForbidden());
        mvc.perform(delete("/reviews/{id}", id).with(oidcLogin().idToken(token -> token.subject("stranger"))).with(csrf()))
            .andExpect(status().isNotFound());
        mvc.perform(delete("/reviews/{id}", Long.MAX_VALUE).with(oidcLogin().idToken(token -> token.subject("owner"))).with(csrf()))
            .andExpect(status().isNotFound());
        org.junit.jupiter.api.Assertions.assertEquals("Conservar", db.queryForObject("SELECT comment FROM section_reviews WHERE id=?", String.class, id));
    }

    @Test void ordersSectionsByHighestRatingThenCount() throws Exception {
        long subject = subject();
        long s1 = section(subject, "01", 2026);
        long s2 = section(subject, "02", 2026);
        long s3 = section(subject, "03", 2026);
        review(s1, 3, "Media", null);
        review(s2, 5, "Excelente", null);
        mvc.perform(get("/reviews/subjects/{id}/sections", subject).with(oidcLogin()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$[0].code").value("02"))
            .andExpect(jsonPath("$[0].rating").value(5.0))
            .andExpect(jsonPath("$[0].reviewCount").value(1))
            .andExpect(jsonPath("$[1].code").value("01"))
            .andExpect(jsonPath("$[1].rating").value(3.0))
            .andExpect(jsonPath("$[1].reviewCount").value(1))
            .andExpect(jsonPath("$[2].code").value("03"))
            .andExpect(jsonPath("$[2].reviewCount").value(0))
            .andExpect(jsonPath("$[2].rating").doesNotExist());
    }

    private long subject() {
        db.update("INSERT INTO academic_plans (career_code,code,name) VALUES ('036','review-test','Plan test')");
        return db.queryForObject("INSERT INTO academic_subjects (career_code,plan_code,code,name) VALUES ('036','review-test','REV','Materia de prueba') RETURNING id", Long.class);
    }
    private long section(long subject, String code, int year) {
        db.update("INSERT INTO academic_periods (year,semester,start_date,end_date) VALUES (?,1,make_date(?,3,1),make_date(?,7,1)) ON CONFLICT (year,semester) DO NOTHING", year,year,year);
        return db.queryForObject("INSERT INTO course_sections (subject_id,academic_period_id,course_code,campus,modality) SELECT ?,id,?,'PASEO_COLON','PRESENCIAL' FROM academic_periods WHERE year=? AND semester=1 RETURNING id", Long.class, subject,code,year);
    }
    private void review(long section, int rating, String comment, Long author) {
        db.update("INSERT INTO section_reviews (section_id,rating,explanations,comment,author_id) VALUES (?,?,?,?,?)", section,rating,rating,comment,author);
    }
}
