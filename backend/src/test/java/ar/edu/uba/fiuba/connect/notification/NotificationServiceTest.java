package ar.edu.uba.fiuba.connect.notification;

import ar.edu.uba.fiuba.connect.calendar.domain.UserEvent;
import ar.edu.uba.fiuba.connect.calendar.infrastructure.UserEventRepository;
import ar.edu.uba.fiuba.connect.forum.domain.ForumSubject;
import ar.edu.uba.fiuba.connect.forum.domain.Post;
import ar.edu.uba.fiuba.connect.forum.domain.Professorship;
import ar.edu.uba.fiuba.connect.notification.api.NotificationDtos;
import ar.edu.uba.fiuba.connect.notification.application.NotificationService;
import ar.edu.uba.fiuba.connect.notification.domain.*;
import ar.edu.uba.fiuba.connect.notification.infrastructure.*;
import ar.edu.uba.fiuba.connect.user.domain.User;
import ar.edu.uba.fiuba.connect.user.infrastructure.PersonalDataRepository;
import ar.edu.uba.fiuba.connect.user.infrastructure.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class NotificationServiceTest {

    private NotificationRepository notificationRepository;
    private NotificationPreferencesRepository preferencesRepository;
    private FollowedSubjectRepository followedSubjectRepository;
    private FollowedProfessorshipRepository followedProfessorshipRepository;
    private UserEventRepository userEventRepository;
    private UserRepository userRepository;
    private PersonalDataRepository personalDataRepository;
    private org.springframework.jdbc.core.JdbcTemplate jdbcTemplate;
    private NotificationService notificationService;

    private User recipient;
    private User actor;

    @BeforeEach
    void setUp() {
        notificationRepository = mock(NotificationRepository.class);
        preferencesRepository = mock(NotificationPreferencesRepository.class);
        followedSubjectRepository = mock(FollowedSubjectRepository.class);
        followedProfessorshipRepository = mock(FollowedProfessorshipRepository.class);
        userEventRepository = mock(UserEventRepository.class);
        userRepository = mock(UserRepository.class);
        personalDataRepository = mock(PersonalDataRepository.class);
        jdbcTemplate = mock(org.springframework.jdbc.core.JdbcTemplate.class);

        notificationService = new NotificationService(
                notificationRepository,
                preferencesRepository,
                followedSubjectRepository,
                followedProfessorshipRepository,
                userEventRepository,
                userRepository,
                personalDataRepository,
                jdbcTemplate
        );

        recipient = User.register("google-1", "user1@fi.uba.ar", "Juan", "Perez");
        ReflectionTestUtils.setField(recipient, "id", 1L);

        actor = User.register("google-2", "user2@fi.uba.ar", "Maria", "Gomez");
        ReflectionTestUtils.setField(actor, "id", 2L);
    }

    @Test
    void creaNotificacionCuandoElTipoEstaHabilitado() {
        NotificationPreferences prefs = NotificationPreferences.defaultPreferences(recipient);
        when(preferencesRepository.findById(1L)).thenReturn(Optional.of(prefs));
        when(notificationRepository.save(any(Notification.class))).thenAnswer(invocation -> invocation.getArgument(0));

        Notification notif = notificationService.notifyUser(
                recipient,
                NotificationType.CONNECTION_REQUEST,
                "Nueva solicitud de conexión",
                "Maria quiere conectar con vos",
                "/conexiones",
                actor,
                "req-1",
                null,
                null
        );

        assertNotNull(notif);
        assertEquals("CONNECTION_REQUEST", notif.getType());
        assertEquals("Nueva solicitud de conexión", notif.getTitle());
        assertEquals("/conexiones", notif.getLinkUrl());
        verify(notificationRepository).save(any(Notification.class));
    }

    @Test
    void noCreaNotificacionCuandoElUsuarioDesactivoEseTipoOpcional() {
        NotificationPreferences prefs = NotificationPreferences.defaultPreferences(recipient);
        prefs.update(
                false, // connectionRequestsEnabled = false
                true, true, true, true, true, true, true
        );
        when(preferencesRepository.findById(1L)).thenReturn(Optional.of(prefs));

        Notification notif = notificationService.notifyUser(
                recipient,
                NotificationType.CONNECTION_REQUEST,
                "Nueva solicitud de conexión",
                "Maria quiere conectar con vos",
                "/conexiones",
                actor,
                "req-1",
                null,
                null
        );

        assertNull(notif);
        verify(notificationRepository, never()).save(any(Notification.class));
    }

    @Test
    void noAutoNotificaAlMismoUsuario() {
        Notification notif = notificationService.notifyUser(
                recipient,
                NotificationType.CONTENT_COMMENTED,
                "Comentario",
                "Comentaste tu propio post",
                "/foros/p/1",
                recipient, // actor == recipient
                "cmt-1",
                null,
                null
        );

        assertNull(notif);
        verify(notificationRepository, never()).save(any(Notification.class));
    }

    @Test
    void marcaNotificacionComoLeida() {
        Notification notif = Notification.create(
                recipient,
                NotificationType.NEW_MESSAGE.name(),
                "Nuevo mensaje",
                "Hola!",
                "/conexiones",
                actor,
                null,
                null,
                null
        );
        when(notificationRepository.findByIdAndUser_Id(10L, 1L)).thenReturn(Optional.of(notif));

        assertFalse(notif.isRead());
        notificationService.markAsRead(recipient, 10L);
        assertTrue(notif.isRead());
        assertNotNull(notif.getReadAt());
    }

    @Test
    void marcaTodasComoLeidas() {
        when(notificationRepository.markAllAsRead(eq(1L), any(OffsetDateTime.class))).thenReturn(5);

        int count = notificationService.markAllAsRead(recipient);
        assertEquals(5, count);
        verify(notificationRepository).markAllAsRead(eq(1L), any(OffsetDateTime.class));
    }

    @Test
    void consultaContadorDeNoLeidas() {
        when(notificationRepository.countByUser_IdAndReadAtIsNull(1L)).thenReturn(3);

        int unread = notificationService.getUnreadCount(recipient);
        assertEquals(3, unread);
    }

    @Test
    void gestionaPreferenciasDeNotificacion() {
        NotificationPreferences prefs = NotificationPreferences.defaultPreferences(recipient);
        when(preferencesRepository.findById(1L)).thenReturn(Optional.of(prefs));
        when(preferencesRepository.save(any(NotificationPreferences.class))).thenAnswer(inv -> inv.getArgument(0));

        NotificationDtos.NotificationPreferencesDto initial = notificationService.getPreferencesDto(recipient);
        assertTrue(initial.connectionRequestsEnabled());
        assertTrue(initial.academicRemindersEnabled());

        NotificationDtos.NotificationPreferencesDto updateReq = new NotificationDtos.NotificationPreferencesDto(
                false, true, false, true, true, false, true, false
        );

        NotificationDtos.NotificationPreferencesDto updated = notificationService.updatePreferences(recipient, updateReq);
        assertFalse(updated.connectionRequestsEnabled());
        assertFalse(updated.messagesEnabled());
        assertFalse(updated.contentCommentsEnabled());
        assertFalse(updated.academicRemindersEnabled());
        assertTrue(updated.connectionAcceptedEnabled());
        assertTrue(updated.matchesEnabled());
    }

    @Test
    void sigueYDejaDeSeguirMateriasYCatedras() {
        when(followedSubjectRepository.existsByUserIdAndSubjectCode(1L, "75.08")).thenReturn(false, false, true);

        assertFalse(notificationService.isFollowingSubject(recipient, "75.08"));
        notificationService.followSubject(recipient, "75.08");
        verify(followedSubjectRepository).save(any(FollowedSubject.class));

        notificationService.unfollowSubject(recipient, "75.08");
        verify(followedSubjectRepository).deleteByUserIdAndSubjectCode(1L, "75.08");

        when(followedProfessorshipRepository.existsByUserIdAndProfessorshipId(1L, 5L)).thenReturn(false, false, true);
        assertFalse(notificationService.isFollowingProfessorship(recipient, 5L));
        notificationService.followProfessorship(recipient, 5L);
        verify(followedProfessorshipRepository).save(any(FollowedProfessorship.class));

        notificationService.unfollowProfessorship(recipient, 5L);
        verify(followedProfessorshipRepository).deleteByUserIdAndProfessorshipId(1L, 5L);
    }

    @Test
    void notificaASeguidoresAlPublicarEnMateriaOCatedra() {
        ForumSubject subject = new ForumSubject("75.08", "Sistemas Distribuidos");
        Professorship prof = mock(Professorship.class);
        when(prof.getId()).thenReturn(10L);
        when(prof.getName()).thenReturn("Cátedra Mendez");

        Post post = mock(Post.class);
        when(post.getId()).thenReturn(100L);
        when(post.getTitle()).thenReturn("Guía 1 de Ejercicios");
        when(post.getSubject()).thenReturn(subject);
        when(post.getProfessorship()).thenReturn(prof);
        when(post.getAuthor()).thenReturn(actor);

        when(followedSubjectRepository.findFollowerUserIdsBySubjectCode("75.08")).thenReturn(List.of(1L, 3L));
        when(followedProfessorshipRepository.findFollowerUserIdsByProfessorshipId(10L)).thenReturn(List.of(1L));

        when(userRepository.findById(1L)).thenReturn(Optional.of(recipient));
        when(preferencesRepository.findById(1L)).thenReturn(Optional.of(NotificationPreferences.defaultPreferences(recipient)));
        when(notificationRepository.save(any(Notification.class))).thenAnswer(inv -> inv.getArgument(0));

        notificationService.notifyFollowersOfPost(post);

        ArgumentCaptor<Notification> captor = ArgumentCaptor.forClass(Notification.class);
        verify(notificationRepository).save(captor.capture());

        Notification saved = captor.getValue();
        assertEquals("FOLLOWED_CONTENT", saved.getType());
        assertTrue(saved.getTitle().contains("Cátedra Mendez"));
        assertEquals("/foros/p/100", saved.getLinkUrl());
    }

    @Test
    void generaRecordatorioDeFechaAcademicaProximaEnAgenda() {
        LocalDate eventDate = LocalDate.now().plusDays(3);
        UserEvent event = UserEvent.create(
                recipient,
                null,
                "1er Parcial Sistemas Operativos",
                "Aula 301 Paseo Colón",
                eventDate,
                eventDate,
                LocalTime.of(19, 0),
                LocalTime.of(22, 0),
                "EXAMENES",
                "#8a2d22"
        );
        ReflectionTestUtils.setField(event, "id", 50L);

        when(userEventRepository.findAllByUserIdOrderByStartDateAscEndDateAsc(1L)).thenReturn(List.of(event));
        String expectedRefId = "agenda_reminder_50_" + eventDate + "_3d";
        when(notificationRepository.existsByUser_IdAndTypeAndReferenceId(1L, "ACADEMIC_REMINDER", expectedRefId))
                .thenReturn(false);
        when(preferencesRepository.findById(1L)).thenReturn(Optional.of(NotificationPreferences.defaultPreferences(recipient)));
        when(notificationRepository.save(any(Notification.class))).thenAnswer(inv -> inv.getArgument(0));

        int reminders = notificationService.checkUpcomingAgendaReminders(recipient);
        assertEquals(1, reminders);

        ArgumentCaptor<Notification> captor = ArgumentCaptor.forClass(Notification.class);
        verify(notificationRepository).save(captor.capture());
        Notification saved = captor.getValue();
        assertEquals("ACADEMIC_REMINDER", saved.getType());
        assertTrue(saved.getTitle().contains("1er Parcial"));
        assertTrue(saved.getTitle().contains("en 3 días"));
        assertEquals("/agenda?view=mine", saved.getLinkUrl());
    }

    @Test
    void noGeneraRecordatorioParaEventosDeCursadaDelPlanificador() {
        LocalDate eventDate = LocalDate.now().plusDays(3);
        UserEvent cursadaEvent = UserEvent.create(
                recipient,
                null,
                "Física I A · Lun 08:00 a 11:00",
                "Comisión 01",
                eventDate,
                eventDate,
                LocalTime.of(8, 0),
                LocalTime.of(11, 0),
                "CURSADA",
                "#2563eb"
        );
        ReflectionTestUtils.setField(cursadaEvent, "id", 60L);

        when(userEventRepository.findAllByUserIdOrderByStartDateAscEndDateAsc(1L)).thenReturn(List.of(cursadaEvent));

        int reminders = notificationService.checkUpcomingAgendaReminders(recipient);
        assertEquals(0, reminders);
        verify(notificationRepository, never()).save(any(Notification.class));
    }

    @Test
    void eliminaNotificacion() {
        Notification notif = Notification.create(recipient, "NEW_MESSAGE", "Msg", "Hola", "/chat", null, null, null, null);
        when(notificationRepository.findByIdAndUser_Id(99L, 1L)).thenReturn(Optional.of(notif));

        notificationService.deleteNotification(recipient, 99L);
        verify(notificationRepository).delete(notif);
    }

    @Test
    void eliminaTodasLasNotificaciones() {
        when(notificationRepository.deleteAllByUser_Id(1L)).thenReturn(5);
        int deleted = notificationService.deleteAllNotifications(recipient);
        assertEquals(5, deleted);
        verify(notificationRepository).deleteAllByUser_Id(1L);
    }

    @Test
    void consultaSugerenciasDeMateriasParaSeguir() {
        when(jdbcTemplate.query(anyString(), any(org.springframework.jdbc.core.RowMapper.class), eq(1L)))
                .thenReturn(List.of(new NotificationDtos.SuggestedSubjectDto("75.08", "Sistemas Operativos", "OBLIGATORIA", 12)));

        List<NotificationDtos.SuggestedSubjectDto> suggestions = notificationService.getSuggestedSubjectsToFollow(recipient);
        assertEquals(1, suggestions.size());
        assertEquals("75.08", suggestions.get(0).code());
        assertEquals("Sistemas Operativos", suggestions.get(0).name());
    }

    @Test
    void consultaMateriasYCatedrasSeguidas() {
        when(jdbcTemplate.query(anyString(), any(org.springframework.jdbc.core.RowMapper.class), eq(1L)))
                .thenReturn(List.of(new NotificationDtos.FollowedSpaceDto("SUBJECT", "75.08", null, "Sistemas Operativos", "Sistemas Operativos", "/foros/m/75.08")));

        List<NotificationDtos.FollowedSpaceDto> followed = notificationService.getFollowedSpaces(recipient);
        assertFalse(followed.isEmpty());
        assertEquals("75.08", followed.get(0).code());
    }
}
