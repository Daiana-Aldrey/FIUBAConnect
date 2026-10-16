package ar.edu.uba.fiuba.connect.auth.api;

import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Set;

@RestController
@RequestMapping("/auth")
public class AuthController {

    @GetMapping("/me")
    public MeResponse me(@AuthenticationPrincipal OidcUser user, Authentication authentication) {
        return new MeResponse(
                user.getAttribute("sub"),
                user.getAttribute("email"),
                user.getAttribute("email_verified"),
                user.getFullName(),
                user.getPicture(),
                authentication.getAuthorities().stream()
                        .map(GrantedAuthority::getAuthority)
                        .collect(java.util.stream.Collectors.toUnmodifiableSet())
        );
    }

    public record MeResponse(
            String googleId,
            String email,
            Object emailVerified,
            String name,
            String picture,
            Set<String> authorities
    ) {
    }
}
