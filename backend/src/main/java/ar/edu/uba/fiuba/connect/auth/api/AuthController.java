package ar.edu.uba.fiuba.connect.auth.api;

import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;

import java.util.Set;

@RestController
@RequestMapping("/auth")
@Tag(name = "Autenticación", description = "Consulta de la identidad autenticada")
public class AuthController {

    @GetMapping("/me")
    @Operation(summary = "Obtener sesión actual", description = "Devuelve los datos de identidad del usuario autenticado con Google.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Sesión autenticada"),
            @ApiResponse(responseCode = "302",
                    description = "No hay una sesión autenticada; redirección al login de Google",
                    content = @Content)
    })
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
