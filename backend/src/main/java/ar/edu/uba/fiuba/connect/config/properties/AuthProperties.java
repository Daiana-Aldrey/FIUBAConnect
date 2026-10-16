package ar.edu.uba.fiuba.connect.config.properties;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "app.auth")
public record AuthProperties(
        String allowedEmailDomain,
        boolean requireVerifiedEmail,
        String frontendUrl            
) {
}