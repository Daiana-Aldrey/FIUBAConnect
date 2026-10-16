package ar.edu.uba.fiuba.connect.config;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class OpenApiConfig {

    @Bean
    OpenAPI fiubaConnectOpenAPI() {
        return new OpenAPI()
                .info(new Info()
                        .title("FIUBAConnect API")
                        .version("v1")
                        .description("API REST de FIUBAConnect. Los endpoints protegidos requieren una sesión iniciada con Google OAuth2."));
    }
}
