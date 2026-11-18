package ar.edu.uba.fiuba.connect.user.api;

import ar.edu.uba.fiuba.connect.storage.StorageService;
import ar.edu.uba.fiuba.connect.user.domain.User;
import ar.edu.uba.fiuba.connect.user.infrastructure.PersonalDataRepository;
import ar.edu.uba.fiuba.connect.user.infrastructure.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oidcLogin;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@Testcontainers
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class UserProfileAvatarIntegrationTest {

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
    @Autowired PersonalDataRepository personalDataRepository;
    @Autowired MockMvc mvc;
    @MockitoBean StorageService storage;

    @Test
    @Transactional
    void actualizaYConsultaAvatarDiceBearYPersonalizado() throws Exception {
        User user = users.saveAndFlush(User.register("user", "avatar@fi.uba.ar", "Ada", "Lovelace"));
        String diceBearUrl = "https://api.dicebear.com/9.x/avataaars/svg?seed=user_7";

        mvc.perform(patch("/users/me/avatar").with(oidcLogin()).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"avatarUrl": "%s"}
                                """.formatted(diceBearUrl)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.avatarUrl").value(diceBearUrl));

        mvc.perform(get("/users/me").with(oidcLogin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.avatarUrl").value(diceBearUrl));

        BufferedImage img = new BufferedImage(100, 100, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        g.setColor(Color.GREEN);
        g.fillRect(0, 0, 100, 100);
        g.dispose();
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        ImageIO.write(img, "png", baos);

        MockMultipartFile file = new MockMultipartFile("file", "foto.png", "image/png", baos.toByteArray());
        String expectedKey = "avatars/user_" + user.getId() + ".jpg";

        mvc.perform(multipart("/users/me/avatar/upload").file(file).with(oidcLogin()).with(csrf()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.avatarUrl").value(expectedKey));

        verify(storage).uploadFile(eq(expectedKey), any(), anyLong(), eq("image/jpeg"));
        assertEquals(expectedKey, personalDataRepository.findByUserGoogleId("user").orElseThrow().getAvatarUrl());
    }
}
