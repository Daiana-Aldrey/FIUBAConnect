package ar.edu.uba.fiuba.connect.reviews.community;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import java.time.Instant;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oidcLogin;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
@Testcontainers @SpringBootTest @AutoConfigureMockMvc @ActiveProfiles("test") @Transactional
class CommunityGuideIntegrationTest {
 @Container static PostgreSQLContainer<?> postgres=new PostgreSQLContainer<>("postgres:17-alpine");
 @DynamicPropertySource static void database(DynamicPropertyRegistry r){r.add("spring.datasource.url",postgres::getJdbcUrl);r.add("spring.datasource.username",postgres::getUsername);r.add("spring.datasource.password",postgres::getPassword);}
 @Autowired MockMvc mvc; @Autowired JdbcTemplate db; @MockitoBean CommunityGuideSource source;
 @Test void requiresSessionAndValidatesSubjectSection() throws Exception {
  mvc.perform(get("/reviews/community").param("subjectId","1").param("sectionId","1")).andExpect(status().isUnauthorized());
  mvc.perform(get("/reviews/community").param("subjectId","0").param("sectionId","1").with(oidcLogin())).andExpect(status().isBadRequest());
  mvc.perform(get("/reviews/community").param("subjectId","9223372036854775807").param("sectionId","1").with(oidcLogin())).andExpect(status().isNotFound());
  verifyNoInteractions(source);
 }
 @Test void usesLatestOfferingTeachersAndFailureDoesNotBreakNativeReviews() throws Exception {
  long subject=subject("2023"); long old=section(subject,2000); long latest=section(subject,2090);
  db.update("INSERT INTO section_professors(section_id,professor) VALUES (?,?)",old,"Volpi Marcelo");
  db.update("INSERT INTO section_professors(section_id,professor) VALUES (?,?)",latest,"Alvarez Hamelin Jose Ignacio (Profesor/a Titular/a)");
  var document=new GuideParser().parse("<h2>Prueba (ZZ901)</h2><h4>Hamelin</h4><p>Información</p><h4>Volpi</h4><p>Otra</p>");
  when(source.read()).thenReturn(new GuideModel.Snapshot("available",Instant.now(),document));
  mvc.perform(get("/reviews/community").param("subjectId",""+subject).param("sectionId",""+old).with(oidcLogin()))
   .andExpect(status().isOk()).andExpect(jsonPath("$.matchStatus").value("matched")).andExpect(jsonPath("$.chair.title").value("Hamelin"));
  when(source.read()).thenReturn(new GuideModel.Snapshot("unavailable",null,null));
  mvc.perform(get("/reviews/community").param("subjectId",""+subject).param("sectionId",""+latest).with(oidcLogin()))
   .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("unavailable"));
  mvc.perform(get("/reviews").param("subjectId",""+subject).param("sectionId",""+latest).with(oidcLogin()))
   .andExpect(status().isOk()).andExpect(jsonPath("$.summary.count").value(0));
 }
 @Test void doesNotAssociateAnotherPlan() throws Exception {
  long subject=subject("guide-test");long section=section(subject,2000);
  mvc.perform(get("/reviews/community").param("subjectId",""+subject).param("sectionId",""+section).with(oidcLogin()))
   .andExpect(status().isOk()).andExpect(jsonPath("$.matchStatus").value("unsupported_plan"));
  verifyNoInteractions(source);
 }
 long subject(String plan){
  db.update("INSERT INTO academic_plans(career_code,code,name) VALUES ('036',?,'Prueba') ON CONFLICT DO NOTHING",plan);
  return db.queryForObject("INSERT INTO academic_subjects(career_code,plan_code,code,name) VALUES ('036',?,'ZZ901','Prueba') RETURNING id",Long.class,plan);
 }
 long section(long subject,int year){
  db.update("INSERT INTO academic_periods(year,semester,start_date,end_date) VALUES (?,1,make_date(?,3,1),make_date(?,7,1)) ON CONFLICT DO NOTHING",year,year,year);
  return db.queryForObject("INSERT INTO course_sections(subject_id,academic_period_id,course_code,campus,modality) SELECT ?,id,'01','PASEO_COLON','PRESENCIAL' FROM academic_periods WHERE year=? AND semester=1 RETURNING id",Long.class,subject,year);
 }
}
