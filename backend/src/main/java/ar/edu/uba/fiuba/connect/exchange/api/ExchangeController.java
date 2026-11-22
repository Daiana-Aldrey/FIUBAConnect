package ar.edu.uba.fiuba.connect.exchange.api;

import ar.edu.uba.fiuba.connect.exchange.application.ExchangeData;
import ar.edu.uba.fiuba.connect.exchange.application.ExchangeService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.util.Map;

@RestController
@RequestMapping("/exchange")
@Tag(name = "Cambio de comisión", description = "Solicitudes de intercambio 1x1 entre comisiones")
public class ExchangeController {

    private final ExchangeService exchangeService;

    public ExchangeController(ExchangeService exchangeService) {
        this.exchangeService = exchangeService;
    }

    @GetMapping
    @Operation(summary = "Cargar materias, comisiones y solicitudes del usuario")
    public ExchangeData load(@AuthenticationPrincipal OidcUser user) {
        return exchangeService.load(user.getSubject());
    }

    @PostMapping("/requests")
    @Operation(summary = "Publicar una solicitud de cambio de comisión")
    public ExchangeData publish(@AuthenticationPrincipal OidcUser user,
                                @RequestBody PublishRequest body) {
        return exchangeService.publish(
                user.getSubject(), body.subjectId(), body.currentId(), body.desiredId());
    }

    @PostMapping("/requests/{id}/cancel")
    @Operation(summary = "Cancelar una solicitud propia")
    public ExchangeData cancel(@AuthenticationPrincipal OidcUser user,
                               @PathVariable Long id) {
        return exchangeService.cancel(user.getSubject(), id);
    }

    @PostMapping("/requests/{id}/respond")
    @Operation(summary = "Aceptar o rechazar un match")
    public ExchangeData respond(@AuthenticationPrincipal OidcUser user,
                                @PathVariable Long id,
                                @RequestBody RespondRequest body) {
        return exchangeService.respond(user.getSubject(), id, body.decision());
    }

    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<Map<String, String>> handleStatusException(ResponseStatusException ex) {
        String message = ex.getReason() != null && !ex.getReason().isBlank()
                ? ex.getReason()
                : "No se pudo completar la operación.";
        return ResponseEntity.status(ex.getStatusCode()).body(Map.of("message", message));
    }

    public record PublishRequest(String subjectId, String currentId, String desiredId) {
    }

    public record RespondRequest(String decision) {
    }
}
