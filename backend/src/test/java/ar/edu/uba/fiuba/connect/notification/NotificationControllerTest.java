package ar.edu.uba.fiuba.connect.notification;

import ar.edu.uba.fiuba.connect.forum.application.ForumAccessService;
import ar.edu.uba.fiuba.connect.notification.api.NotificationController;
import ar.edu.uba.fiuba.connect.notification.api.NotificationDtos;
import ar.edu.uba.fiuba.connect.notification.application.NotificationService;
import ar.edu.uba.fiuba.connect.notification.domain.Notification;
import ar.edu.uba.fiuba.connect.notification.domain.NotificationType;
import ar.edu.uba.fiuba.connect.user.domain.User;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.http.ResponseEntity;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.OffsetDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class NotificationControllerTest {

    private NotificationService notificationService;
    private ForumAccessService forumAccessService;
    private NotificationController controller;
    private OidcUser oidcUser;
    private User appUser;

    @BeforeEach
    void setUp() {
        notificationService = mock(NotificationService.class);
        forumAccessService = mock(ForumAccessService.class);
        Environment environment = mock(Environment.class);
        when(environment.acceptsProfiles(any(Profiles.class))).thenReturn(true);
        controller = new NotificationController(
                notificationService,
                forumAccessService,
                environment);

        oidcUser = mock(OidcUser.class);
        when(oidcUser.getSubject()).thenReturn("google-sub-123");

        appUser = User.register("google-sub-123", "test@fi.uba.ar", "Test", "User");
        ReflectionTestUtils.setField(appUser, "id", 1L);
        when(forumAccessService.requireCompleted("google-sub-123")).thenReturn(appUser);
    }

    @Test
    void listaNotificacionesPaginadas() {
        var dto = new NotificationDtos.NotificationDto(
                1L,
                "CONNECTION_REQUEST",
                "Solicitud de conexión",
                "Hola!",
                "/conexiones",
                null,
                null,
                null,
                false,
                OffsetDateTime.now()
        );
        var pageResponse = new NotificationDtos.PageResponse<>(List.of(dto), 0, 20, 1, 1);
        when(notificationService.getNotifications(eq(appUser), eq(false), eq(0), eq(20))).thenReturn(pageResponse);

        var result = controller.getNotifications(oidcUser, 0, 20, false);
        assertEquals(1, result.items().size());
        assertEquals("CONNECTION_REQUEST", result.items().get(0).type());
    }

    @Test
    void contadorDeNoLeidas() {
        when(notificationService.getUnreadCount(appUser)).thenReturn(4);

        var count = controller.getUnreadCount(oidcUser);
        assertEquals(4, count.count());
    }

    @Test
    void marcarComoLeida() {
        doNothing().when(notificationService).markAsRead(appUser, 10L);

        var response = controller.markNotificationRead(10L, oidcUser);
        assertTrue(response.getStatusCode().is2xxSuccessful());
        verify(notificationService).markAsRead(appUser, 10L);
    }

    @Test
    void marcarTodasComoLeidas() {
        when(notificationService.markAllAsRead(appUser)).thenReturn(3);

        var response = controller.markAllRead(oidcUser);
        assertTrue(response.getStatusCode().is2xxSuccessful());
        assertEquals(0, response.getBody().count());
        verify(notificationService).markAllAsRead(appUser);
    }

    @Test
    void consultaYActualizaPreferencias() {
        var initial = new NotificationDtos.NotificationPreferencesDto(
                true, true, true, true, true, true, true, true
        );
        when(notificationService.getPreferencesDto(appUser)).thenReturn(initial);

        var res = controller.getPreferences(oidcUser);
        assertTrue(res.connectionRequestsEnabled());

        var updateReq = new NotificationDtos.NotificationPreferencesDto(
                false, true, false, true, true, false, true, false
        );
        when(notificationService.updatePreferences(eq(appUser), any())).thenReturn(updateReq);

        var updated = controller.updatePreferences(oidcUser, updateReq);
        assertFalse(updated.connectionRequestsEnabled());
        verify(notificationService).updatePreferences(eq(appUser), any());
    }

    @Test
    void checkRemindersEjecutaVerificacionDeAgenda() {
        when(notificationService.checkUpcomingAgendaReminders(appUser)).thenReturn(2);

        var res = controller.checkReminders(oidcUser);
        assertEquals(2, res.getBody().count());
    }

    @Test
    void demoTriggerDisparaNotificacionDeCualquierTipo() {
        Notification dummyNotif = Notification.create(
                appUser,
                "NEW_MESSAGE",
                "Nuevo mensaje",
                "Mensaje de prueba",
                "/conexiones",
                null,
                "demo_1",
                null,
                null
        );
        ReflectionTestUtils.setField(dummyNotif, "id", 99L);

        when(notificationService.notifyUser(
                eq(appUser),
                eq(NotificationType.NEW_MESSAGE),
                anyString(),
                anyString(),
                anyString(),
                isNull(),
                anyString(),
                isNull(),
                isNull()
        )).thenReturn(dummyNotif);

        var req = new NotificationDtos.TriggerNotificationRequest(
                "NEW_MESSAGE",
                "Nuevo mensaje",
                "Mensaje de prueba",
                "/conexiones",
                null
        );

        var res = controller.triggerDemoNotification(oidcUser, req);
        assertEquals(201, res.getStatusCode().value());
        assertNotNull(res.getBody());
        assertEquals("NEW_MESSAGE", res.getBody().type());
    }

    @Test
    void eliminaNotificacionIndividual() {
        var res = controller.deleteNotification(15L, oidcUser);
        assertEquals(204, res.getStatusCode().value());
        verify(notificationService).deleteNotification(appUser, 15L);
    }

    @Test
    void eliminaTodasLasNotificaciones() {
        var res = controller.deleteAllNotifications(oidcUser);
        assertEquals(204, res.getStatusCode().value());
        verify(notificationService).deleteAllNotifications(appUser);
    }

    @Test
    void sigueYMuestraEstadoDeMateria() {
        when(notificationService.isFollowingSubject(appUser, "75.08")).thenReturn(true);
        var status = controller.getSubjectFollowStatus("75.08", oidcUser);
        assertTrue(status.following());

        var response = controller.followSubject("75.08", oidcUser);
        assertTrue(response.getStatusCode().is2xxSuccessful());
        verify(notificationService).followSubject(appUser, "75.08");
    }

    @Test
    void dejaDeSeguirMateria() {
        var response = controller.unfollowSubject("75.08", oidcUser);
        assertTrue(response.getStatusCode().is2xxSuccessful());
        verify(notificationService).unfollowSubject(appUser, "75.08");
    }

    @Test
    void listaEspaciosSeguidos() {
        when(notificationService.getFollowedSpaces(appUser)).thenReturn(List.of(
                new NotificationDtos.FollowedSpaceDto("SUBJECT", "75.08", null, "Sistemas Distribuidos", "Sistemas Distribuidos", "/foros/m/75.08")
        ));
        var list = controller.getFollowedSpaces(oidcUser);
        assertEquals(1, list.size());
        assertEquals("75.08", list.get(0).code());
    }
}
