package ar.edu.uba.fiuba.connect.notification.api;

import ar.edu.uba.fiuba.connect.forum.application.ForumAccessService;
import ar.edu.uba.fiuba.connect.notification.application.NotificationService;
import ar.edu.uba.fiuba.connect.notification.domain.NotificationType;
import ar.edu.uba.fiuba.connect.user.domain.User;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

@RestController
@RequestMapping("/notifications")
@Tag(name = "Notifications", description = "Centro de notificaciones y preferencias del estudiante")
public class NotificationController {

    private final NotificationService notificationService;
    private final ForumAccessService access;
    private final Environment environment;

    public NotificationController(NotificationService notificationService, ForumAccessService access, Environment environment) {
        this.notificationService = notificationService;
        this.access = access;
        this.environment = environment;
    }

    private User requireUser(OidcUser user) {
        if (user == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Sesión requerida");
        }
        return access.requireCompleted(user.getSubject());
    }

    @GetMapping
    @Operation(summary = "Obtener notificaciones paginadas")
    public NotificationDtos.PageResponse<NotificationDtos.NotificationDto> getNotifications(
            @AuthenticationPrincipal OidcUser user,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(defaultValue = "false") boolean unreadOnly
    ) {
        User appUser = requireUser(user);
        return notificationService.getNotifications(appUser, unreadOnly, page, size);
    }

    @GetMapping("/unread-count")
    @Operation(summary = "Contador de notificaciones no leídas")
    public NotificationDtos.UnreadCountDto getUnreadCount(@AuthenticationPrincipal OidcUser user) {
        User appUser = requireUser(user);
        return new NotificationDtos.UnreadCountDto(notificationService.getUnreadCount(appUser));
    }

    @PatchMapping("/{id}")
    @Operation(summary = "Marcar notificación como leída")
    public ResponseEntity<Void> markNotificationRead(
            @PathVariable Long id,
            @AuthenticationPrincipal OidcUser user
    ) {
        User appUser = requireUser(user);
        notificationService.markAsRead(appUser, id);
        return ResponseEntity.ok().build();
    }

    @PatchMapping("/{id}/read")
    @Operation(summary = "Marcar notificación como leída (ruta alternativa)")
    public ResponseEntity<Void> markNotificationReadAlt(
            @PathVariable Long id,
            @AuthenticationPrincipal OidcUser user
    ) {
        return markNotificationRead(id, user);
    }

    @PatchMapping("/read-all")
    @Operation(summary = "Marcar todas las notificaciones como leídas")
    public ResponseEntity<NotificationDtos.UnreadCountDto> markAllRead(
            @AuthenticationPrincipal OidcUser user
    ) {
        User appUser = requireUser(user);
        int marked = notificationService.markAllAsRead(appUser);
        return ResponseEntity.ok(new NotificationDtos.UnreadCountDto(0));
    }

    @PostMapping("/mark-all-read")
    @Operation(summary = "Marcar todas como leídas (POST)")
    public ResponseEntity<NotificationDtos.UnreadCountDto> markAllReadPost(
            @AuthenticationPrincipal OidcUser user
    ) {
        return markAllRead(user);
    }

    @DeleteMapping("/{id}")
    @Operation(summary = "Eliminar una notificación")
    public ResponseEntity<Void> deleteNotification(
            @PathVariable Long id,
            @AuthenticationPrincipal OidcUser user
    ) {
        User appUser = requireUser(user);
        notificationService.deleteNotification(appUser, id);
        return ResponseEntity.noContent().build();
    }

    @DeleteMapping
    @Operation(summary = "Eliminar todas las notificaciones")
    public ResponseEntity<Void> deleteAllNotifications(
            @AuthenticationPrincipal OidcUser user
    ) {
        User appUser = requireUser(user);
        notificationService.deleteAllNotifications(appUser);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/preferences")
    @Operation(summary = "Obtener configuración de notificaciones")
    public NotificationDtos.NotificationPreferencesDto getPreferences(
            @AuthenticationPrincipal OidcUser user
    ) {
        User appUser = requireUser(user);
        return notificationService.getPreferencesDto(appUser);
    }

    @PutMapping("/preferences")
    @Operation(summary = "Guardar configuración de notificaciones")
    public NotificationDtos.NotificationPreferencesDto updatePreferences(
            @AuthenticationPrincipal OidcUser user,
            @RequestBody NotificationDtos.NotificationPreferencesDto preferencesDto
    ) {
        User appUser = requireUser(user);
        return notificationService.updatePreferences(appUser, preferencesDto);
    }

    @PostMapping("/check-reminders")
    @Operation(summary = "Comprobar y generar recordatorios de fechas académicas agendadas")
    public ResponseEntity<NotificationDtos.UnreadCountDto> checkReminders(
            @AuthenticationPrincipal OidcUser user
    ) {
        User appUser = requireUser(user);
        int generated = notificationService.checkUpcomingAgendaReminders(appUser);
        return ResponseEntity.ok(new NotificationDtos.UnreadCountDto(generated));
    }

    @GetMapping("/follows/suggested")
    @Operation(summary = "Obtener sugerencias de materias en curso para seguir")
    public List<NotificationDtos.SuggestedSubjectDto> getSuggestedSubjects(
            @AuthenticationPrincipal OidcUser user
    ) {
        User appUser = requireUser(user);
        return notificationService.getSuggestedSubjectsToFollow(appUser);
    }

    @GetMapping("/follows/mine")
    @Operation(summary = "Obtener materias y cátedras seguidas por el estudiante")
    public List<NotificationDtos.FollowedSpaceDto> getFollowedSpaces(
            @AuthenticationPrincipal OidcUser user
    ) {
        User appUser = requireUser(user);
        return notificationService.getFollowedSpaces(appUser);
    }

    @GetMapping("/follows/subjects/{code}")
    public NotificationDtos.FollowStatusDto getSubjectFollowStatus(
            @PathVariable String code,
            @AuthenticationPrincipal OidcUser user
    ) {
        User appUser = requireUser(user);
        return new NotificationDtos.FollowStatusDto(notificationService.isFollowingSubject(appUser, code));
    }

    @PostMapping("/follows/subjects/{code}")
    public ResponseEntity<Void> followSubject(
            @PathVariable String code,
            @AuthenticationPrincipal OidcUser user
    ) {
        User appUser = requireUser(user);
        notificationService.followSubject(appUser, code);
        return ResponseEntity.ok().build();
    }

    @DeleteMapping("/follows/subjects/{code}")
    public ResponseEntity<Void> unfollowSubject(
            @PathVariable String code,
            @AuthenticationPrincipal OidcUser user
    ) {
        User appUser = requireUser(user);
        notificationService.unfollowSubject(appUser, code);
        return ResponseEntity.ok().build();
    }

    @GetMapping("/follows/professorships/{id}")
    public NotificationDtos.FollowStatusDto getProfessorshipFollowStatus(
            @PathVariable Long id,
            @AuthenticationPrincipal OidcUser user
    ) {
        User appUser = requireUser(user);
        return new NotificationDtos.FollowStatusDto(notificationService.isFollowingProfessorship(appUser, id));
    }

    @PostMapping("/follows/professorships/{id}")
    public ResponseEntity<Void> followProfessorship(
            @PathVariable Long id,
            @AuthenticationPrincipal OidcUser user
    ) {
        User appUser = requireUser(user);
        notificationService.followProfessorship(appUser, id);
        return ResponseEntity.ok().build();
    }

    @DeleteMapping("/follows/professorships/{id}")
    public ResponseEntity<Void> unfollowProfessorship(
            @PathVariable Long id,
            @AuthenticationPrincipal OidcUser user
    ) {
        User appUser = requireUser(user);
        notificationService.unfollowProfessorship(appUser, id);
        return ResponseEntity.ok().build();
    }

    @PostMapping("/demo-trigger")
    @Operation(summary = "Simular / disparar una notificación de prueba para el usuario actual")
    public ResponseEntity<NotificationDtos.NotificationDto> triggerDemoNotification(
            @AuthenticationPrincipal OidcUser user,
            @RequestBody NotificationDtos.TriggerNotificationRequest req
    ) {
        if (!environment.acceptsProfiles(Profiles.of("dev"))) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Endpoint no disponible");
        }
        User appUser = requireUser(user);
        NotificationType type = NotificationType.fromString(req.type());
        if (type == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Tipo de notificación desconocido: " + req.type());
        }

        String title = (req.title() != null && !req.title().isBlank()) ? req.title() : type.getDefaultTitle();
        String message = (req.message() != null && !req.message().isBlank())
                ? req.message()
                : switch (type) {
            case CONNECTION_REQUEST -> "Un compañero te ha enviado una solicitud de conexión.";
            case CONNECTION_ACCEPTED -> "Tu solicitud de conexión ha sido aceptada.";
            case CONNECTION_REJECTED -> "Tu solicitud de conexión ha sido rechazada.";
            case NEW_MESSAGE -> "Recibiste un nuevo mensaje en tu conversación.";
            case MATCH_FOUND -> "¡Se encontró un nuevo match compatible para tu intercambio de comisión!";
            case MATCH_UPDATED -> "Una de tus solicitudes o matches tuvo una actualización.";
            case CONTENT_COMMENTED -> "Alguien respondió a tu publicación o comentario.";
            case FOLLOWED_CONTENT -> "Hay nueva actividad relevante en una de tus materias o cátedras seguidas.";
            case ACADEMIC_REMINDER -> "Tenés un evento agendado próximo en tu agenda.";
            default -> "Notificación del sistema";
        };

        String link = (req.link() != null && !req.link().isBlank())
                ? req.link()
                : switch (type) {
            case CONNECTION_REQUEST, CONNECTION_ACCEPTED, CONNECTION_REJECTED, NEW_MESSAGE -> "/conexiones";
            case MATCH_FOUND, MATCH_UPDATED -> "/conexiones/cambio-comision";
            case CONTENT_COMMENTED, FOLLOWED_CONTENT -> "/foros";
            case ACADEMIC_REMINDER -> "/agenda?view=mine";
            default -> "/home";
        };

        var notification = notificationService.notifyUser(
                appUser,
                type,
                title,
                message,
                link,
                null,
                "demo_" + System.currentTimeMillis(),
                null,
                null
        );

        if (notification == null) {
            // El usuario tiene desactivado este tipo de notificación en sus preferencias!
            return ResponseEntity.status(HttpStatus.ACCEPTED).build();
        }

        return ResponseEntity.status(HttpStatus.CREATED).body(
                new NotificationDtos.NotificationDto(
                        notification.getId(),
                        notification.getType(),
                        notification.getTitle(),
                        notification.getMessage(),
                        notification.getLinkUrl(),
                        null,
                        null,
                        notification.getReferenceId(),
                        false,
                        notification.getCreatedAt()
                )
        );
    }
}
