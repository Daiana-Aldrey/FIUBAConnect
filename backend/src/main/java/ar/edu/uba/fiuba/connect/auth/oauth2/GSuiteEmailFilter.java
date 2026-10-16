package ar.edu.uba.fiuba.connect.auth.oauth2;

import ar.edu.uba.fiuba.connect.config.properties.AuthProperties;
import ar.edu.uba.fiuba.connect.user.application.UserService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.client.oidc.userinfo.OidcUserRequest;
import org.springframework.security.oauth2.client.oidc.userinfo.OidcUserService;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.oidc.user.DefaultOidcUser;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.stereotype.Component;

import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Map;

@Component
public class GSuiteEmailFilter extends OidcUserService {

    private static final Logger log = LoggerFactory.getLogger(GSuiteEmailFilter.class);

    private final AuthProperties authProperties;
    private final UserService userService;                   

    public GSuiteEmailFilter(AuthProperties authProperties, UserService userService) {
        this.authProperties = authProperties;
        this.userService = userService;                          
    }

    @Override
    public OidcUser loadUser(OidcUserRequest userRequest) throws OAuth2AuthenticationException {
        OidcUser oidcUser = super.loadUser(userRequest);
        Map<String, Object> attributes = oidcUser.getAttributes();

        String email = extractEmail(attributes);
        verifyEmailVerified(attributes);
        verifyDomain(email);

        userService.registerIfAbsent(
                oidcUser.getSubject(),
                email,
                oidcUser.getGivenName(),
                oidcUser.getFamilyName());

        log.info("Login aceptado para {}", email);

        Collection<SimpleGrantedAuthority> authorities = List.of(
                new SimpleGrantedAuthority("ROLE_USER"));

        return new DefaultOidcUser(
                authorities, oidcUser.getIdToken(), oidcUser.getUserInfo(), "sub");
    }

    private String extractEmail(Map<String, Object> attributes) {
        Object email = attributes.get("email");
        if (email == null || email.toString().isBlank()) {
            throw new OAuth2AuthenticationException(
                    new OAuth2Error("invalid_user_info"),
                    "Google no devolvio el email del usuario");
        }
        return email.toString().trim().toLowerCase(Locale.ROOT);
    }

    private void verifyEmailVerified(Map<String, Object> attributes) {
        if (!authProperties.requireVerifiedEmail()) {
            return;
        }
        if (!Boolean.TRUE.equals(attributes.get("email_verified"))) {
            throw new OAuth2AuthenticationException(
                    new OAuth2Error("email_not_verified"),
                    "El email de Google no figura como verificado");
        }
    }

    private void verifyDomain(String email) {
        String allowedDomain = authProperties.allowedEmailDomain();
        if (allowedDomain == null || allowedDomain.isBlank()) {
            throw new OAuth2AuthenticationException(
                    new OAuth2Error("domain_not_configured"),
                    "app.auth.allowed-email-domain no esta configurado");
        }

        int separator = email.lastIndexOf('@');
        String domain = separator < 0 ? "" : email.substring(separator + 1);

        if (!domain.equalsIgnoreCase(allowedDomain.trim())) {
            log.warn("Login rechazado: dominio '{}' no permitido", domain);
            throw new OAuth2AuthenticationException(
                    new OAuth2Error("invalid_domain"),
                    "El dominio del email no pertenece a la institucion");
        }
    }
}