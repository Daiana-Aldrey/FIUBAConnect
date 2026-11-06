package ar.edu.uba.fiuba.connect.notification;

import ar.edu.uba.fiuba.connect.exchange.application.ExchangeService;
import ar.edu.uba.fiuba.connect.exchange.domain.ExchangeMatchEntity;
import ar.edu.uba.fiuba.connect.exchange.domain.ExchangeRequestEntity;
import ar.edu.uba.fiuba.connect.exchange.domain.ExchangeStatus;
import ar.edu.uba.fiuba.connect.exchange.infrastructure.ExchangeMatchRepository;
import ar.edu.uba.fiuba.connect.exchange.infrastructure.ExchangeRequestRepository;
import ar.edu.uba.fiuba.connect.notification.application.NotificationService;
import ar.edu.uba.fiuba.connect.notification.domain.NotificationType;
import ar.edu.uba.fiuba.connect.scheduler.domain.AcademicPeriod;
import ar.edu.uba.fiuba.connect.scheduler.domain.SectionEntity;
import ar.edu.uba.fiuba.connect.scheduler.domain.Subject;
import ar.edu.uba.fiuba.connect.scheduler.infrastructure.AcademicPeriodRepository;
import ar.edu.uba.fiuba.connect.scheduler.infrastructure.SectionRepository;
import ar.edu.uba.fiuba.connect.scheduler.infrastructure.SectionScheduleRepository;
import ar.edu.uba.fiuba.connect.scheduler.infrastructure.SubjectRepository;
import ar.edu.uba.fiuba.connect.user.domain.PersonalData;
import ar.edu.uba.fiuba.connect.user.domain.User;
import ar.edu.uba.fiuba.connect.user.infrastructure.PersonalDataRepository;
import ar.edu.uba.fiuba.connect.user.infrastructure.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class ExchangeNotificationTest {

    private UserRepository userRepository;
    private PersonalDataRepository personalDataRepository;
    private SubjectRepository subjectRepository;
    private SectionRepository sectionRepository;
    private SectionScheduleRepository scheduleRepository;
    private AcademicPeriodRepository periodRepository;
    private ExchangeRequestRepository requestRepository;
    private ExchangeMatchRepository matchRepository;
    private NotificationService notificationService;
    private ExchangeService exchangeService;

    private User userA;
    private User userB;
    private Subject subject;
    private AcademicPeriod period;
    private SectionEntity section1;
    private SectionEntity section2;

    @BeforeEach
    void setUp() {
        userRepository = mock(UserRepository.class);
        personalDataRepository = mock(PersonalDataRepository.class);
        subjectRepository = mock(SubjectRepository.class);
        sectionRepository = mock(SectionRepository.class);
        scheduleRepository = mock(SectionScheduleRepository.class);
        periodRepository = mock(AcademicPeriodRepository.class);
        requestRepository = mock(ExchangeRequestRepository.class);
        matchRepository = mock(ExchangeMatchRepository.class);
        notificationService = mock(NotificationService.class);

        exchangeService = new ExchangeService(
                userRepository,
                personalDataRepository,
                subjectRepository,
                sectionRepository,
                scheduleRepository,
                periodRepository,
                requestRepository,
                matchRepository,
                notificationService
        );

        userA = User.register("google-a", "a@fi.uba.ar", "Ana", "Lopez");
        ReflectionTestUtils.setField(userA, "id", 101L);
        ReflectionTestUtils.setField(userA.getPersonalData(), "careerCode", "036");

        userB = User.register("google-b", "b@fi.uba.ar", "Bruno", "Diaz");
        ReflectionTestUtils.setField(userB, "id", 102L);
        ReflectionTestUtils.setField(userB.getPersonalData(), "careerCode", "036");

        subject = mock(Subject.class);
        when(subject.getId()).thenReturn(1L);
        when(subject.getName()).thenReturn("Sistemas Distribuidos");

        period = mock(AcademicPeriod.class);
        when(period.getId()).thenReturn(1L);

        section1 = mock(SectionEntity.class);
        when(section1.getId()).thenReturn(11L);
        when(section1.getCourseCode()).thenReturn("01");

        section2 = mock(SectionEntity.class);
        when(section2.getId()).thenReturn(12L);
        when(section2.getCourseCode()).thenReturn("02");
    }

    @Test
    void notificaMatchFoundCuandoSeEncuentraCoincidencia() {
        when(userRepository.findByGoogleId("google-a")).thenReturn(Optional.of(userA));
        when(subjectRepository.findById(1L)).thenReturn(Optional.of(subject));
        when(subjectRepository.findEnabledByCareer("036")).thenReturn(List.of(subject));
        when(periodRepository.findFirstByOrderByYearDescSemesterDesc()).thenReturn(Optional.of(period));
        when(sectionRepository.findBySubject_IdAndAcademicPeriod_IdAndCourseCode(1L, 1L, "01")).thenReturn(Optional.of(section1));
        when(sectionRepository.findBySubject_IdAndAcademicPeriod_IdAndCourseCode(1L, 1L, "02")).thenReturn(Optional.of(section2));

        ExchangeRequestEntity reqA = ExchangeRequestEntity.pending(userA, subject, period, section1, section2);
        ReflectionTestUtils.setField(reqA, "id", 501L);
        when(requestRepository.save(any(ExchangeRequestEntity.class))).thenReturn(reqA);

        ExchangeRequestEntity reqB = ExchangeRequestEntity.pending(userB, subject, period, section2, section1);
        ReflectionTestUtils.setField(reqB, "id", 502L);

        when(requestRepository.findInverse(1L, 1L, ExchangeStatus.PENDING, 12L, 11L, 101L))
                .thenReturn(List.of(reqB));

        exchangeService.publish("google-a", "1", "01", "02");

        // Verify notifications sent to both users
        verify(notificationService).notifyUser(
                eq(userA),
                eq(NotificationType.MATCH_FOUND),
                anyString(),
                anyString(),
                eq("/conexiones/cambio-comision"),
                eq(userB),
                eq("match_501"),
                isNull(),
                isNull()
        );

        verify(notificationService).notifyUser(
                eq(userB),
                eq(NotificationType.MATCH_FOUND),
                anyString(),
                anyString(),
                eq("/conexiones/cambio-comision"),
                eq(userA),
                eq("match_502"),
                isNull(),
                isNull()
        );
    }

    @Test
    void notificaConnectionAcceptedCuandoAmbosAceptan() {
        when(userRepository.findByGoogleId("google-a")).thenReturn(Optional.of(userA));

        ExchangeRequestEntity reqA = ExchangeRequestEntity.pending(userA, subject, period, section1, section2);
        ReflectionTestUtils.setField(reqA, "id", 501L);
        reqA.markMatched();

        ExchangeRequestEntity reqB = ExchangeRequestEntity.pending(userB, subject, period, section2, section1);
        ReflectionTestUtils.setField(reqB, "id", 502L);
        reqB.markMatched();
        reqB.accept(); // B ya aceptó

        ExchangeMatchEntity match = ExchangeMatchEntity.between(reqA, reqB);
        ReflectionTestUtils.setField(match, "id", 999L);

        when(requestRepository.findByIdAndUser_GoogleId(501L, "google-a")).thenReturn(Optional.of(reqA));
        when(matchRepository.findByRequestA_IdOrRequestB_Id(501L, 501L)).thenReturn(Optional.of(match));

        exchangeService.respond("google-a", 501L, "accept");

        // Ambos aceptaron -> Se debe notificar CONNECTION_ACCEPTED a los dos
        verify(notificationService).notifyUser(
                eq(userA),
                eq(NotificationType.CONNECTION_ACCEPTED),
                anyString(),
                anyString(),
                eq("/conexiones/cambio-comision"),
                eq(userB),
                eq("match_confirmed_999"),
                isNull(),
                isNull()
        );

        verify(notificationService).notifyUser(
                eq(userB),
                eq(NotificationType.CONNECTION_ACCEPTED),
                anyString(),
                anyString(),
                eq("/conexiones/cambio-comision"),
                eq(userA),
                eq("match_confirmed_999"),
                isNull(),
                isNull()
        );
    }

    @Test
    void notificaMatchUpdatedCuandoSeCancelaUnMatch() {
        when(userRepository.findByGoogleId("google-a")).thenReturn(Optional.of(userA));

        ExchangeRequestEntity reqA = ExchangeRequestEntity.pending(userA, subject, period, section1, section2);
        ReflectionTestUtils.setField(reqA, "id", 501L);
        reqA.markMatched();

        ExchangeRequestEntity reqB = ExchangeRequestEntity.pending(userB, subject, period, section2, section1);
        ReflectionTestUtils.setField(reqB, "id", 502L);
        reqB.markMatched();

        ExchangeMatchEntity match = ExchangeMatchEntity.between(reqA, reqB);

        when(requestRepository.findByIdAndUser_GoogleId(501L, "google-a")).thenReturn(Optional.of(reqA));
        when(matchRepository.findByRequestA_IdOrRequestB_Id(501L, 501L)).thenReturn(Optional.of(match));

        exchangeService.cancel("google-a", 501L);

        verify(notificationService).notifyUser(
                eq(userB),
                eq(NotificationType.MATCH_UPDATED),
                anyString(),
                anyString(),
                eq("/conexiones/cambio-comision"),
                eq(userA),
                eq("match_cancelled_501"),
                isNull(),
                isNull()
        );
    }
}
