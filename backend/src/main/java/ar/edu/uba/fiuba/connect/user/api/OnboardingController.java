package ar.edu.uba.fiuba.connect.user.api;

import ar.edu.uba.fiuba.connect.user.application.OnboardingAlreadyCompletedException;
import ar.edu.uba.fiuba.connect.user.application.UserService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/users/me/onboarding")
@Tag(name = "Onboarding", description = "Intereses y preferencias elegidos al registrarse")
public class OnboardingController {

    private final UserService userService;

    public OnboardingController(UserService userService) {
        this.userService = userService;
    }

    @PostMapping
    @Operation(summary = "Completar onboarding",
            description = "Guarda los intereses y preferencias iniciales del usuario y marca el onboarding como completado.")
    @ApiResponses({
            @ApiResponse(responseCode = "204", description = "Onboarding completado"),
            @ApiResponse(responseCode = "400", description = "Datos inválidos", content = @Content),
            @ApiResponse(responseCode = "401", description = "No hay una sesión autenticada", content = @Content),
            @ApiResponse(responseCode = "403", description = "Falta o es inválido el token CSRF", content = @Content),
            @ApiResponse(responseCode = "409", description = "El onboarding ya fue completado", content = @Content)
    })
    public ResponseEntity<Void> completeOnboarding(
            @AuthenticationPrincipal OidcUser user,
            @Valid @RequestBody OnboardingDtos.CompleteOnboardingRequest request) {
        userService.completeOnboarding(user.getSubject(), request.interests(), request.campus(), request.shift());
        return ResponseEntity.noContent().build();
    }

    @GetMapping
    @Operation(summary = "Ver intereses y preferencias",
            description = "Devuelve los intereses, la sede y el turno elegidos por el usuario.")
    public UserService.OnboardingPreferences getPreferences(@AuthenticationPrincipal OidcUser user) {
        return userService.getPreferences(user.getSubject());
    }

    @PutMapping
    @Operation(summary = "Editar intereses y preferencias",
            description = "Reemplaza los intereses, la sede y el turno elegidos al registrarse.")
    @ApiResponses({
            @ApiResponse(responseCode = "204", description = "Preferencias actualizadas"),
            @ApiResponse(responseCode = "400", description = "Datos inválidos", content = @Content),
            @ApiResponse(responseCode = "401", description = "No hay una sesión autenticada", content = @Content),
            @ApiResponse(responseCode = "403", description = "Falta o es inválido el token CSRF", content = @Content)
    })
    public ResponseEntity<Void> updatePreferences(
            @AuthenticationPrincipal OidcUser user,
            @Valid @RequestBody OnboardingDtos.CompleteOnboardingRequest request) {
        userService.updatePreferences(user.getSubject(), request.interests(), request.campus(), request.shift());
        return ResponseEntity.noContent().build();
    }

    @ExceptionHandler(OnboardingAlreadyCompletedException.class)
    public ResponseEntity<Map<String, String>> handleAlreadyCompleted(OnboardingAlreadyCompletedException exception) {
        return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("message", exception.getMessage()));
    }
}
