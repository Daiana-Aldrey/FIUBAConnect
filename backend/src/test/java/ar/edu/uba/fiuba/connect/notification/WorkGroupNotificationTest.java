package ar.edu.uba.fiuba.connect.notification;

import ar.edu.uba.fiuba.connect.groups.application.GroupStudentAccess;
import ar.edu.uba.fiuba.connect.groups.application.JoinRequestService;
import ar.edu.uba.fiuba.connect.groups.domain.JoinRequestStatus;
import ar.edu.uba.fiuba.connect.groups.infrastructure.JoinRequestRepository;
import ar.edu.uba.fiuba.connect.notification.application.NotificationService;
import ar.edu.uba.fiuba.connect.notification.domain.NotificationType;
import ar.edu.uba.fiuba.connect.user.domain.User;
import ar.edu.uba.fiuba.connect.user.infrastructure.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class WorkGroupNotificationTest {

    private JoinRequestRepository requests;
    private GroupStudentAccess access;
    private UserRepository userRepository;
    private NotificationService notificationService;
    private JoinRequestService joinRequestService;

    private User owner;
    private User applicant;

    @BeforeEach
    void setUp() {
        requests = mock(JoinRequestRepository.class);
        access = mock(GroupStudentAccess.class);
        userRepository = mock(UserRepository.class);
        notificationService = mock(NotificationService.class);

        joinRequestService = new JoinRequestService(
                requests,
                access,
                userRepository,
                notificationService
        );

        owner = User.register("google-owner", "owner@fi.uba.ar", "Martin", "Buchwald");
        ReflectionTestUtils.setField(owner, "id", 101L);
        owner.getPersonalData().update("Martin", "Buchwald", "036", null, null);

        applicant = User.register("google-applicant", "applicant@fi.uba.ar", "Ana", "Lopez");
        ReflectionTestUtils.setField(applicant, "id", 102L);
        applicant.getPersonalData().update("Ana", "Lopez", "036", null, null);
    }

    @Test
    void notificaConnectionRequestAlResponsableCuandoUnEstudianteSePostula() {
        when(access.student("google-applicant")).thenReturn(102L);

        JoinRequestRepository.Target target = new JoinRequestRepository.Target(
                101L,
                true,
                "Algoritmos y Programación III",
                "01",
                "Resolver guías en grupo"
        );
        when(requests.target(10L)).thenReturn(Optional.of(target));
        when(requests.insert(10L, 102L)).thenReturn(Optional.of(501L));

        when(userRepository.findById(101L)).thenReturn(Optional.of(owner));
        when(userRepository.findById(102L)).thenReturn(Optional.of(applicant));

        JoinRequestService.Submitted result = joinRequestService.submit("google-applicant", 10L);

        assertEquals(501L, result.id());
        assertEquals(JoinRequestStatus.PENDING, result.status());

        verify(notificationService).notifyUser(
                eq(owner),
                eq(NotificationType.CONNECTION_REQUEST),
                eq("Nueva solicitud para tu grupo de trabajo"),
                contains("Ana Lopez quiere unirse a tu grupo de Algoritmos y Programación III (Comisión 01)"),
                eq("/conexiones/grupos-de-trabajo"),
                eq(applicant),
                eq("work_group_request_501"),
                isNull(),
                isNull()
        );
    }

    @Test
    void notificaConnectionAcceptedAlPostulanteCuandoEsAceptado() {
        when(access.student("google-owner")).thenReturn(101L);

        JoinRequestRepository.LockedRequest locked = new JoinRequestRepository.LockedRequest(
                JoinRequestStatus.PENDING,
                102L,
                "Algoritmos y Programación III",
                "01",
                "Resolver guías en grupo"
        );
        when(requests.lockOwnedRequest(501L, 101L)).thenReturn(Optional.of(locked));
        when(requests.takeVacancy(501L)).thenReturn(true);

        when(userRepository.findById(102L)).thenReturn(Optional.of(applicant));
        when(userRepository.findById(101L)).thenReturn(Optional.of(owner));

        joinRequestService.decide("google-owner", 501L, JoinRequestStatus.ACCEPTED);

        verify(requests).decide(501L, JoinRequestStatus.ACCEPTED);
        verify(notificationService).notifyUser(
                eq(applicant),
                eq(NotificationType.CONNECTION_ACCEPTED),
                eq("¡Solicitud de grupo aceptada!"),
                contains("Martin Buchwald aceptó tu solicitud para unirte al grupo de Algoritmos y Programación III (Comisión 01)"),
                eq("/conexiones/grupos-de-trabajo"),
                eq(owner),
                eq("work_group_request_accepted_501"),
                isNull(),
                isNull()
        );
    }

    @Test
    void notificaConnectionRejectedAlPostulanteCuandoEsRechazado() {
        when(access.student("google-owner")).thenReturn(101L);

        JoinRequestRepository.LockedRequest locked = new JoinRequestRepository.LockedRequest(
                JoinRequestStatus.PENDING,
                102L,
                "Algoritmos y Programación III",
                "01",
                "Resolver guías en grupo"
        );
        when(requests.lockOwnedRequest(501L, 101L)).thenReturn(Optional.of(locked));

        when(userRepository.findById(102L)).thenReturn(Optional.of(applicant));
        when(userRepository.findById(101L)).thenReturn(Optional.of(owner));

        joinRequestService.decide("google-owner", 501L, JoinRequestStatus.REJECTED);

        verify(requests).decide(501L, JoinRequestStatus.REJECTED);
        verify(notificationService).notifyUser(
                eq(applicant),
                eq(NotificationType.CONNECTION_REJECTED),
                eq("Solicitud de grupo rechazada"),
                contains("Martin Buchwald rechazó tu solicitud para unirte al grupo de Algoritmos y Programación III (Comisión 01)"),
                eq("/conexiones/grupos-de-trabajo"),
                eq(owner),
                eq("work_group_request_rejected_501"),
                isNull(),
                isNull()
        );
    }
}
