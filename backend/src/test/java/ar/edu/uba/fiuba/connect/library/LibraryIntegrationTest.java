package ar.edu.uba.fiuba.connect.library;

import ar.edu.uba.fiuba.connect.storage.StorageService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.OidcLoginRequestPostProcessor;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.startsWith;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oidcLogin;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@Testcontainers
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class LibraryIntegrationTest {

    @Container
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:17-alpine");

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", postgres::getJdbcUrl);
        registry.add("spring.datasource.username", postgres::getUsername);
        registry.add("spring.datasource.password", postgres::getPassword);
    }

    @MockitoBean StorageService storage;
    @Autowired JdbcTemplate db;
    @Autowired MockMvc mvc;
    final ObjectMapper json = new ObjectMapper();

    long postId;

    @BeforeEach
    void seed() {
        long authorId = db.queryForObject(
            "INSERT INTO users (google_id, onboarding_completed) VALUES ('lib-author', true) RETURNING id", Long.class);
        db.update("INSERT INTO users (google_id, onboarding_completed) VALUES ('lib-owner', true), ('lib-other', true)");
        db.update("INSERT INTO forum_subjects (code, name) VALUES ('LIB1', 'Análisis II'), ('LIB2', 'Álgebra')");
        long topicId = db.queryForObject(
            "INSERT INTO topics (subject_code, name) VALUES ('LIB1', 'General') RETURNING id", Long.class);
        postId = db.queryForObject("""
            INSERT INTO posts (author_id, type, subject_code, topic_id, title, body, material_kind)
            VALUES (?, 'MATERIAL', 'LIB1', ?, 'Resumen de Gauss', 'Contenido', 'RESUMEN') RETURNING id
            """, Long.class, authorId, topicId);
    }

    @Test
    void createsSearchesAndFiltersOwnItems() throws Exception {
        createNote("Checklist final", "Repasar AVL y heaps", "LIB1", "RESUMEN");
        mvc.perform(post("/library/items").with(as("lib-owner")).with(csrf())
                .contentType("application/json")
                .content("""
                    {"kind":"LINK","title":"Visualizador","url":"cs.usfca.edu/~galles","subject_code":"LIB2","material_kind":"OTRO"}
                    """))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.url").value("https://cs.usfca.edu/~galles"));

        mvc.perform(get("/library/items").with(as("lib-owner")))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.total_elements").value(2))
            .andExpect(jsonPath("$.counts.NOTE").value(1))
            .andExpect(jsonPath("$.counts.LINK").value(1));

        mvc.perform(get("/library/items").param("q", "heaps").with(as("lib-owner")))
            .andExpect(jsonPath("$.items.length()").value(1))
            .andExpect(jsonPath("$.items[0].title").value("Checklist final"));
        mvc.perform(get("/library/items").param("subject_code", "LIB2").with(as("lib-owner")))
            .andExpect(jsonPath("$.items.length()").value(1))
            .andExpect(jsonPath("$.items[0].subject.name").value("Álgebra"));
        mvc.perform(get("/library/items").param("material_kind", "RESUMEN").param("kind", "NOTE").with(as("lib-owner")))
            .andExpect(jsonPath("$.items.length()").value(1));
    }

    @Test
    void itemsArePrivateToTheirOwner() throws Exception {
        long itemId = createNote("Mi nota", "Privada", null, null);

        mvc.perform(get("/library/items").with(as("lib-other")))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.total_elements").value(0));
        mvc.perform(get("/library/items/" + itemId).with(as("lib-other")))
            .andExpect(status().isNotFound());
        mvc.perform(put("/library/items/" + itemId).with(as("lib-other")).with(csrf())
                .contentType("application/json").content("{\"title\":\"Hackeado\",\"body\":\"x\"}"))
            .andExpect(status().isNotFound());
        mvc.perform(delete("/library/items/" + itemId).with(as("lib-other")).with(csrf()))
            .andExpect(status().isNotFound());
        mvc.perform(get("/library/items"))
            .andExpect(status().isUnauthorized());

        assertEquals("Mi nota", db.queryForObject("SELECT title FROM library_items WHERE id = ?", String.class, itemId));
    }

    @Test
    void editsAndValidatesItems() throws Exception {
        long itemId = createNote("Borrador", "Texto", null, null);

        mvc.perform(put("/library/items/" + itemId).with(as("lib-owner")).with(csrf())
                .contentType("application/json")
                .content("{\"title\":\"Final\",\"body\":\"Texto nuevo\",\"subject_code\":\"LIB1\",\"material_kind\":\"APUNTE\"}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.title").value("Final"))
            .andExpect(jsonPath("$.material_kind").value("APUNTE"));

        mvc.perform(post("/library/items").with(as("lib-owner")).with(csrf())
                .contentType("application/json")
                .content("{\"kind\":\"NOTE\",\"title\":\" \",\"body\":\"\",\"material_kind\":\"PARCIAL\"}"))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.errors.length()").value(3));
    }

    @Test
    void removingASavedPostKeepsThePublication() throws Exception {
        mvc.perform(post("/library/posts/" + postId).with(as("lib-owner")).with(csrf()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.kind").value("NOTE"))
            .andExpect(jsonPath("$.origin").value("COMMUNITY"))
            .andExpect(jsonPath("$.subject.code").value("LIB1"))
            .andExpect(jsonPath("$.material_kind").value("RESUMEN"))
            .andExpect(jsonPath("$.source_post.id").value(postId));
        mvc.perform(post("/library/posts/" + postId).with(as("lib-owner")).with(csrf()))
            .andExpect(status().isOk());
        mvc.perform(get("/library/posts/" + postId).with(as("lib-owner")))
            .andExpect(jsonPath("$.saved").value(true));
        assertEquals(1, db.queryForObject("SELECT COUNT(*) FROM library_items WHERE source_post_id = ?", Integer.class, postId));

        mvc.perform(delete("/library/posts/" + postId).with(as("lib-owner")).with(csrf()))
            .andExpect(status().isNoContent());

        mvc.perform(get("/library/posts/" + postId).with(as("lib-owner")))
            .andExpect(jsonPath("$.saved").value(false));
        assertEquals(1, db.queryForObject("SELECT COUNT(*) FROM posts WHERE id = ?", Integer.class, postId));
        verify(storage, never()).deleteFile(anyString());
    }

    @Test
    void communityItemsTakeTheirTypeFromThePostAndFilterTogetherWithOwnItems() throws Exception {
        db.update("INSERT INTO post_links (post_id, url) VALUES (?, 'https://ejemplo.com/gauss')", postId);
        mvc.perform(post("/library/posts/" + postId).with(as("lib-owner")).with(csrf()))
            .andExpect(jsonPath("$.kind").value("LINK"))
            .andExpect(jsonPath("$.origin").value("COMMUNITY"))
            .andExpect(jsonPath("$.url").value("https://ejemplo.com/gauss"));
        mvc.perform(post("/library/items").with(as("lib-owner")).with(csrf())
                .contentType("application/json")
                .content("{\"kind\":\"LINK\",\"title\":\"Mi enlace\",\"url\":\"https://mio.com\"}"))
            .andExpect(jsonPath("$.origin").value("OWN"));
        createNote("Nota propia", "Texto", null, null);

        mvc.perform(get("/library/items").param("kind", "LINK").with(as("lib-owner")))
            .andExpect(jsonPath("$.items.length()").value(2))
            .andExpect(jsonPath("$.counts.LINK").value(2))
            .andExpect(jsonPath("$.origin_counts.OWN").value(2))
            .andExpect(jsonPath("$.origin_counts.COMMUNITY").value(1));
        mvc.perform(get("/library/items").param("kind", "LINK").param("origin", "COMMUNITY").with(as("lib-owner")))
            .andExpect(jsonPath("$.items.length()").value(1))
            .andExpect(jsonPath("$.items[0].source_post.id").value(postId));
        mvc.perform(get("/library/items").param("origin", "OWN").with(as("lib-owner")))
            .andExpect(jsonPath("$.items.length()").value(2));
    }

    @Test
    void communityItemsOnlyEditTheirOwnCopy() throws Exception {
        db.update("INSERT INTO post_links (post_id, url) VALUES (?, 'https://ejemplo.com/gauss')", postId);
        String body = mvc.perform(post("/library/posts/" + postId).with(as("lib-owner")).with(csrf()))
            .andReturn().getResponse().getContentAsString();
        long itemId = json.readTree(body).get("id").asLong();

        mvc.perform(put("/library/items/" + itemId).with(as("lib-owner")).with(csrf())
                .contentType("application/json")
                .content("{\"title\":\"Para el parcial\",\"url\":\"https://otro.com\",\"material_kind\":\"APUNTE\"}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.title").value("Para el parcial"))
            .andExpect(jsonPath("$.url").value("https://ejemplo.com/gauss"))
            .andExpect(jsonPath("$.origin").value("COMMUNITY"));
        assertEquals("Resumen de Gauss", db.queryForObject("SELECT title FROM posts WHERE id = ?", String.class, postId));
    }

    @Test
    void keepsTheReferenceWhenTheAuthorDeletesThePost() throws Exception {
        String body = mvc.perform(post("/library/posts/" + postId).with(as("lib-owner")).with(csrf()))
            .andReturn().getResponse().getContentAsString();
        long itemId = json.readTree(body).get("id").asLong();

        db.update("DELETE FROM posts WHERE id = ?", postId);

        mvc.perform(get("/library/items/" + itemId).with(as("lib-owner")))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.source_post").doesNotExist())
            .andExpect(jsonPath("$.source_title").value("Resumen de Gauss"));
    }

    @Test
    void uploadsDocumentsAndDeletesOnlyOwnFiles() throws Exception {
        var pdf = new MockMultipartFile("file", "apunte.pdf", "application/pdf", "%PDF-1.4 contenido".getBytes());
        String body = mvc.perform(multipart("/library/items/upload").file(pdf)
                .param("material_kind", "APUNTE").with(as("lib-owner")).with(csrf()))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.kind").value("DOCUMENT"))
            .andExpect(jsonPath("$.title").value("apunte"))
            .andExpect(jsonPath("$.mime_type").value("application/pdf"))
            .andReturn().getResponse().getContentAsString();
        long itemId = json.readTree(body).get("id").asLong();
        verify(storage).uploadFile(startsWith("library/"), any(), anyLong(), eq("application/pdf"));

        var html = new MockMultipartFile("file", "exploit.html", "text/html", "<script></script>".getBytes());
        mvc.perform(multipart("/library/items/upload").file(html).with(as("lib-owner")).with(csrf()))
            .andExpect(status().isBadRequest());

        String path = db.queryForObject("SELECT file_path FROM library_items WHERE id = ?", String.class, itemId);
        mvc.perform(delete("/library/items/" + itemId).with(as("lib-owner")).with(csrf()))
            .andExpect(status().isNoContent());
        verify(storage).deleteFile(path);
    }

    @Test
    void storageDoesNotServeLibraryFiles() throws Exception {
        mvc.perform(get("/storage/library/1/archivo.pdf").with(as("lib-other")))
            .andExpect(status().isNotFound());
        verify(storage, never()).getObject(anyString());
    }

    private long createNote(String title, String body, String subject, String material) throws Exception {
        String request = json.writeValueAsString(java.util.Map.of(
            "kind", "NOTE", "title", title, "body", body,
            "subject_code", subject == null ? "" : subject,
            "material_kind", material == null ? "" : material));
        String response = mvc.perform(post("/library/items").with(as("lib-owner")).with(csrf())
                .contentType("application/json").content(request))
            .andExpect(status().isCreated())
            .andReturn().getResponse().getContentAsString();
        return json.readTree(response).get("id").asLong();
    }

    private static OidcLoginRequestPostProcessor as(String googleId) {
        return oidcLogin().idToken(t -> t.subject(googleId));
    }
}
