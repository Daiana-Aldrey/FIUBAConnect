package ar.edu.uba.fiuba.connect.auth.api;

import ar.edu.uba.fiuba.connect.user.application.UserService;
import ar.edu.uba.fiuba.connect.user.domain.User;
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

    private final UserService userService;                      

    public AuthController(UserService userService) {             
        this.userService = userService;                         
    }                                                           

    @GetMapping("/me")
    @Operation(summary = "Obtener sesión actual", description = "Devuelve los datos de identidad del usuario autenticado con Google.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Sesión autenticada"),
            @ApiResponse(responseCode = "401",                   
                    description = "No hay una sesión autenticada",
                    content = @Content)
    })
    public MeResponse me(@AuthenticationPrincipal OidcUser user, Authentication authentication) {
        // La sesión puede sobrevivir a que el usuario se borre de la base: si falta, se vuelve a registrar.
        User dbUser = userService.registerIfAbsent(
                user.getSubject(), user.getEmail(), user.getGivenName(), user.getFamilyName());
        return new MeResponse(
                user.getAttribute("sub"),
                user.getAttribute("email"),
                user.getAttribute("email_verified"),
                user.getFullName(),
                user.getPicture(),
                authentication.getAuthorities().stream()
                        .map(GrantedAuthority::getAuthority)
                        .collect(java.util.stream.Collectors.toUnmodifiableSet()),   
                dbUser.isOnboardingCompleted()                 
        );
    }

    public record MeResponse(
            String googleId,
            String email,
            Object emailVerified,
            String name,
            String picture,
            Set<String> authorities,                           
            boolean onboardingCompleted                          
    ) {
    }
}