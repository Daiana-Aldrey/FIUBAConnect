package ar.edu.uba.fiuba.connect.connection.api;

import ar.edu.uba.fiuba.connect.activity.application.ActivityService;
import ar.edu.uba.fiuba.connect.connection.application.ConnectionService;
import ar.edu.uba.fiuba.connect.connection.application.UserSearchService;
import ar.edu.uba.fiuba.connect.user.domain.PersonalData;
import ar.edu.uba.fiuba.connect.user.domain.User;
import ar.edu.uba.fiuba.connect.user.infrastructure.PersonalDataRepository;
import ar.edu.uba.fiuba.connect.user.infrastructure.UserRepository;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/connections")
@Tag(name = "Conexiones", description = "Solicitudes de conexión entre estudiantes")
public class ConnectionController {

    private final ConnectionService connectionService;
    private final UserSearchService userSearchService;
    private final ActivityService activityService;
    private final UserRepository userRepository;
    private final PersonalDataRepository personalDataRepository;

    public ConnectionController(ConnectionService connectionService, UserSearchService userSearchService, ActivityService activityService, UserRepository userRepository, PersonalDataRepository personalDataRepository) {
        this.connectionService = connectionService;
        this.userSearchService = userSearchService;
        this.activityService = activityService;
        this.userRepository = userRepository;
        this.personalDataRepository = personalDataRepository;
    }

    private Long currentUserId(OidcUser user) {
        return userRepository.findByGoogleId(user.getSubject())
                .map(User::getId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Usuario no encontrado"));
    }

    @PostMapping("/requests")
    @Operation(summary = "Enviar solicitud de conexión a otro usuario")
    public ConnectionService.ConnectionRequestDTO createRequest(
            @AuthenticationPrincipal OidcUser user,
            @RequestBody CreateRequestRequest body) {
        ConnectionService.ConnectionRequestDTO dto = connectionService.createRequest(user.getSubject(), body.targetUserId());
        String targetName = personalDataRepository.findByUserId(body.targetUserId())
                .map(pd -> {
                    String first = pd.getFirstName();
                    String last = pd.getLastName();
                    String name = ((first != null && !first.isBlank()) ? first : "") + " " + ((last != null && !last.isBlank()) ? last : "");
                    return name.trim().isEmpty() ? "un usuario" : name.trim();
                })
                .orElse("un usuario");
        activityService.logActivity(currentUserId(user), "CONNECTION_REQUEST_SENT", "CONNECTION_REQUEST", dto.id(), null, Map.of("target_user_id", body.targetUserId(), "target_user_name", targetName));
        return dto;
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
        ConnectionService.ConnectionRequestDTO dto = connectionService.acceptRequest(user.getSubject(), id);
        activityService.logActivity(currentUserId(user), "CONNECTION_ACCEPTED", "CONNECTION_REQUEST", dto.id(), null, Map.of("target_user_id", dto.fromUserId()));
        return dto;
    }

    @PutMapping("/requests/{id}/reject")
    @Operation(summary = "Rechazar una solicitud de conexión")
    public ConnectionService.ConnectionRequestDTO rejectRequest(
            @AuthenticationPrincipal OidcUser user,
            @PathVariable Long id) {
        ConnectionService.ConnectionRequestDTO dto = connectionService.rejectRequest(user.getSubject(), id);
        activityService.logActivity(currentUserId(user), "CONNECTION_REJECTED", "CONNECTION_REQUEST", dto.id(), null, Map.of("target_user_id", dto.fromUserId()));
        return dto;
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

    @DeleteMapping("/connections/{otherUserId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Desconectarse de un usuario con el que hay conexión establecida")
    public void disconnect(
            @AuthenticationPrincipal OidcUser user,
            @PathVariable Long otherUserId) {
        connectionService.disconnect(user.getSubject(), otherUserId);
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

    @GetMapping("/search")
    @Operation(summary = "Buscar estudiantes por nombre (10 por página); si no hay coincidencias devuelve perfiles sugeridos por afinidad")
    public UserSearchService.UserSearchPageDTO searchUsers(
            @AuthenticationPrincipal OidcUser user,
            @RequestParam("q") String query,
            @RequestParam(required = false) String career,
            @RequestParam(defaultValue = "0") int page) {
        return userSearchService.search(user.getSubject(), query, career, page);
    }

    public record CreateRequestRequest(Long targetUserId) {}
}