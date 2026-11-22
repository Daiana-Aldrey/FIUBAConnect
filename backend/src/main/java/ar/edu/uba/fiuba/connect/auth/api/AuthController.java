package ar.edu.uba.fiuba.connect.auth.api;

import ar.edu.uba.fiuba.connect.user.application.UserService;
import ar.edu.uba.fiuba.connect.user.domain.User;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.security.web.authentication.logout.SecurityContextLogoutHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;

import java.util.Optional;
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
    public ResponseEntity<MeResponse> me(@AuthenticationPrincipal OidcUser user, Authentication authentication,
                                         HttpServletRequest request, HttpServletResponse response) {
        // La sesión puede sobrevivir a que el usuario se borre de la base: si falta, se cierra la sesión
        // para que vuelva a pasar por el login, que es donde se registra (GSuiteEmailFilter).
        Optional<User> dbUser = userService.findByGoogleId(user.getSubject());
        if (dbUser.isEmpty()) {
            new SecurityContextLogoutHandler().logout(request, response, authentication);
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }
        HttpHeaders headers = new HttpHeaders();
        headers.setCacheControl(CacheControl.noStore());
        return ResponseEntity.ok().headers(headers).body(new MeResponse(
                user.getAttribute("sub"),
                user.getAttribute("email"),
                user.getAttribute("email_verified"),
                user.getFullName(),
                user.getGivenName(),
                user.getFamilyName(),
                user.getPicture(),
                authentication.getAuthorities().stream()
                        .map(GrantedAuthority::getAuthority)
                        .collect(java.util.stream.Collectors.toUnmodifiableSet()),
                dbUser.get().isOnboardingCompleted()
        ));
    }

    public record MeResponse(
            String googleId,
            String email,
            Object emailVerified,
            String name,
            String givenName,
            String familyName,
            String picture,
            Set<String> authorities,                           
            boolean onboardingCompleted                          
    ) {
    }
}