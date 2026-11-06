package ar.edu.uba.fiuba.connect.connection.api;

import ar.edu.uba.fiuba.connect.connection.application.ConnectionService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/connections")
@Tag(name = "Conexiones", description = "Solicitudes de conexión entre estudiantes")
public class ConnectionController {

    private final ConnectionService connectionService;

    public ConnectionController(ConnectionService connectionService) {
        this.connectionService = connectionService;
    }

    @PostMapping("/requests")
    @Operation(summary = "Enviar solicitud de conexión a otro usuario")
    public ConnectionService.ConnectionRequestDTO createRequest(
            @AuthenticationPrincipal OidcUser user,
            @RequestBody CreateRequestRequest body) {
        return connectionService.createRequest(user.getSubject(), body.targetUserId());
    }

    @GetMapping("/requests/sent")
    @Operation(summary = "Listar solicitudes enviadas")
    public List<ConnectionService.ConnectionRequestDTO> getSentRequests(@AuthenticationPrincipal OidcUser user) {
        return connectionService.getSentRequests(user.getSubject());
    }

    @GetMapping("/requests/received")
    @Operation(summary = "Listar solicitudes recibidas")
    public List<ConnectionService.ConnectionRequestDTO> getReceivedRequests(@AuthenticationPrincipal OidcUser user) {
        return connectionService.getReceivedRequests(user.getSubject());
    }

    @GetMapping("/requests/pending")
    @Operation(summary = "Listar solicitudes pendientes recibidas")
    public List<ConnectionService.ConnectionRequestDTO> getPendingReceivedRequests(@AuthenticationPrincipal OidcUser user) {
        return connectionService.getPendingReceivedRequests(user.getSubject());
    }

    @PutMapping("/requests/{id}/accept")
    @Operation(summary = "Aceptar una solicitud de conexión")
    public ConnectionService.ConnectionRequestDTO acceptRequest(
            @AuthenticationPrincipal OidcUser user,
            @PathVariable Long id) {
        return connectionService.acceptRequest(user.getSubject(), id);
    }

    @PutMapping("/requests/{id}/reject")
    @Operation(summary = "Rechazar una solicitud de conexión")
    public ConnectionService.ConnectionRequestDTO rejectRequest(
            @AuthenticationPrincipal OidcUser user,
            @PathVariable Long id) {
        return connectionService.rejectRequest(user.getSubject(), id);
    }

    @DeleteMapping("/requests/{id}")
    @Operation(summary = "Cancelar una solicitud de conexión propia")
    public ConnectionService.ConnectionRequestDTO cancelRequest(
            @AuthenticationPrincipal OidcUser user,
            @PathVariable Long id) {
        return connectionService.cancelRequest(user.getSubject(), id);
    }

    @GetMapping("/connections")
    @Operation(summary = "Listar conexiones establecidas")
    public List<ConnectionService.UserConnectionDTO> getConnections(@AuthenticationPrincipal OidcUser user) {
        return connectionService.getConnections(user.getSubject());
    }

    @GetMapping("/status/{otherUserId}")
    @Operation(summary = "Consultar estado de conexión con otro usuario")
    public ConnectionService.ConnectionStatusDTO getConnectionStatus(
            @AuthenticationPrincipal OidcUser user,
            @PathVariable Long otherUserId) {
        return connectionService.getConnectionStatus(user.getSubject(), otherUserId);
    }

    @GetMapping("/suggested")
    @Operation(summary = "Obtener matches sugeridos")
    public List<ConnectionService.SuggestedMatchDTO> getSuggestedMatches(
            @AuthenticationPrincipal OidcUser user,
            @RequestParam(defaultValue = "20") int limit) {
        return connectionService.getSuggestedMatches(user.getSubject(), limit);
    }

    @GetMapping("/profile/{userId}")
    @Operation(summary = "Obtener perfil resumido de otro usuario")
    public ConnectionService.PublicProfileDTO getPublicProfile(
            @AuthenticationPrincipal OidcUser user,
            @PathVariable Long userId) {
        return connectionService.getPublicProfile(user.getSubject(), userId);
    }

    public record CreateRequestRequest(Long targetUserId) {}
}