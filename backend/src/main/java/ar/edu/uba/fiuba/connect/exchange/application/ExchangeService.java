package ar.edu.uba.fiuba.connect.exchange.application;

import ar.edu.uba.fiuba.connect.exchange.domain.ExchangeMatchEntity;
import ar.edu.uba.fiuba.connect.exchange.domain.ExchangeRequestEntity;
import ar.edu.uba.fiuba.connect.exchange.domain.ExchangeStatus;
import ar.edu.uba.fiuba.connect.exchange.infrastructure.ExchangeMatchRepository;
import ar.edu.uba.fiuba.connect.exchange.infrastructure.ExchangeRequestRepository;
import ar.edu.uba.fiuba.connect.activity.application.ActivityService;
import ar.edu.uba.fiuba.connect.notification.application.NotificationService;
import ar.edu.uba.fiuba.connect.notification.domain.NotificationType;
import ar.edu.uba.fiuba.connect.scheduler.domain.AcademicPeriod;
import ar.edu.uba.fiuba.connect.scheduler.domain.SectionEntity;
import ar.edu.uba.fiuba.connect.scheduler.domain.SectionScheduleEntity;
import ar.edu.uba.fiuba.connect.scheduler.domain.Subject;
import ar.edu.uba.fiuba.connect.scheduler.infrastructure.AcademicPeriodRepository;
import ar.edu.uba.fiuba.connect.scheduler.infrastructure.SectionRepository;
import ar.edu.uba.fiuba.connect.scheduler.infrastructure.SectionScheduleRepository;
import ar.edu.uba.fiuba.connect.scheduler.infrastructure.SubjectRepository;
import ar.edu.uba.fiuba.connect.user.domain.PersonalData;
import ar.edu.uba.fiuba.connect.user.domain.User;
import ar.edu.uba.fiuba.connect.user.infrastructure.PersonalDataRepository;
import ar.edu.uba.fiuba.connect.user.infrastructure.UserRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.DayOfWeek;
import java.time.format.DateTimeFormatter;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

@Service
public class ExchangeService {

    private static final DateTimeFormatter TIME_FORMAT = DateTimeFormatter.ofPattern("HH:mm");

    private static final Map<DayOfWeek, String> DAY_LABELS = Map.of(
            DayOfWeek.MONDAY, "Lun",
            DayOfWeek.TUESDAY, "Mar",
            DayOfWeek.WEDNESDAY, "Mié",
            DayOfWeek.THURSDAY, "Jue",
            DayOfWeek.FRIDAY, "Vie",
            DayOfWeek.SATURDAY, "Sáb",
            DayOfWeek.SUNDAY, "Dom"
    );

    private static final List<ExchangeStatus> ACTIVE_STATUSES = List.of(
            ExchangeStatus.PENDING,
            ExchangeStatus.MATCHED,
            ExchangeStatus.ACCEPTED
    );

    private final UserRepository userRepository;
    private final PersonalDataRepository personalDataRepository;
    private final SubjectRepository subjectRepository;
    private final SectionRepository sectionRepository;
    private final SectionScheduleRepository scheduleRepository;
    private final AcademicPeriodRepository periodRepository;
    private final ExchangeRequestRepository requestRepository;
    private final ExchangeMatchRepository matchRepository;
    private final NotificationService notificationService;
    private final ActivityService activityService;

    public ExchangeService(UserRepository userRepository,
                           PersonalDataRepository personalDataRepository,
                           SubjectRepository subjectRepository,
                           SectionRepository sectionRepository,
                           SectionScheduleRepository scheduleRepository,
                           AcademicPeriodRepository periodRepository,
                           ExchangeRequestRepository requestRepository,
                           ExchangeMatchRepository matchRepository,
                           NotificationService notificationService,
                           ActivityService activityService) {
        this.userRepository = userRepository;
        this.personalDataRepository = personalDataRepository;
        this.subjectRepository = subjectRepository;
        this.sectionRepository = sectionRepository;
        this.scheduleRepository = scheduleRepository;
        this.periodRepository = periodRepository;
        this.requestRepository = requestRepository;
        this.matchRepository = matchRepository;
        this.notificationService = notificationService;
        this.activityService = activityService;
    }

    @Transactional(readOnly = true)
    public ExchangeData load(String googleId) {
        User user = requireUser(googleId);
        Optional<AcademicPeriod> currentPeriod = periodRepository.findFirstByOrderByYearDescSemesterDesc();
        if (currentPeriod.isEmpty()) {
            return new ExchangeData(List.of(), List.of());
        }

        Long periodId = currentPeriod.get().getId();
        Set<Long> subjectIds = subjectIdsFor(user);

        List<SectionEntity> sections = sectionRepository.findByAcademicPeriod_Id(periodId).stream()
                .filter(section -> subjectIds.contains(section.getSubject().getId()))
                .toList();

        Map<Long, List<SectionScheduleEntity>> schedulesBySection = scheduleRepository
                .findBySection_AcademicPeriod_Id(periodId).stream()
                .collect(Collectors.groupingBy(schedule -> schedule.getSection().getId()));

        Map<Long, List<SectionEntity>> sectionsBySubject = sections.stream()
                .collect(Collectors.groupingBy(section -> section.getSubject().getId()));

        List<ExchangeData.SubjectView> subjects = sectionsBySubject.values().stream()
                .map(subjectSections -> toSubjectView(subjectSections, schedulesBySection))
                .sorted(Comparator.comparing(ExchangeData.SubjectView::name))
                .toList();

        List<ExchangeData.RequestView> requests = requestRepository
                .findByUser_IdOrderByCreatedAtDesc(user.getId()).stream()
                .map(this::toView)
                .toList();

        return new ExchangeData(subjects, requests);
    }

    @Transactional
    public ExchangeData publish(String googleId, String subjectId, String currentId, String desiredId) {
        User user = requireUser(googleId);
        Subject subject = subjectRepository.findById(parseId(subjectId, "materia"))
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "La materia no existe"));

        if (!subjectIdsFor(user).contains(subject.getId())) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN, "Solo podés publicar cambios para materias que estés cursando");
        }

        AcademicPeriod period = periodRepository.findFirstByOrderByYearDescSemesterDesc()
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.CONFLICT, "No hay un período académico vigente"));

        SectionEntity from = resolveSection(subject, period, currentId);
        SectionEntity to = resolveSection(subject, period, desiredId);
        if (from.getId().equals(to.getId())) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST, "Las comisiones deben ser diferentes");
        }

        // Serializa publicaciones de la misma materia y período.
        requestRepository.lockSubjectPeriod(subject.getId() + ":" + period.getId());

        List<ExchangeRequestEntity> activeRequests = requestRepository
                .findByUser_IdAndSubject_IdAndAcademicPeriod_IdAndStatusIn(
                        user.getId(), subject.getId(), period.getId(), ACTIVE_STATUSES);

        if (activeRequests.stream().anyMatch(existing -> existing.getStatus() == ExchangeStatus.ACCEPTED)) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT, "Ya tenés un intercambio confirmado para esta materia en este período");
        }

        Optional<ExchangeRequestEntity> differentCurrent = activeRequests.stream()
                .filter(existing -> !existing.getFromSection().getId().equals(from.getId()))
                .findFirst();
        if (differentCurrent.isPresent()) {
            String existingCode = differentCurrent.get().getFromSection().getCourseCode();
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Ya tenés una solicitud activa para esta materia desde la comisión " + existingCode
                            + ". Para crear otra solicitud debés usar la misma comisión actual.");
        }

        if (activeRequests.stream().anyMatch(existing ->
                existing.getFromSection().getId().equals(from.getId())
                        && existing.getToSection().getId().equals(to.getId()))) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Ya tenés una solicitud activa para cambiar de la comisión "
                            + from.getCourseCode() + " a la " + to.getCourseCode());
        }

        ExchangeRequestEntity request = requestRepository.save(
                ExchangeRequestEntity.pending(user, subject, period, from, to));

        activityService.logActivity(
                user.getId(),
                "EXCHANGE_REQUEST_SENT",
                "EXCHANGE_REQUEST",
                request.getId(),
                subject.getCode(),
                Map.of("subject_name", subject.getName())
        );

        requestRepository.findInverse(
                        subject.getId(), period.getId(), ExchangeStatus.PENDING,
                        to.getId(), from.getId(), user.getId())
                .stream()
                .findFirst()
                .ifPresent(peer -> {
                    request.markMatched();
                    peer.markMatched();
                    matchRepository.save(ExchangeMatchEntity.between(request, peer));

                    notificationService.notifyUser(
                            user,
                            NotificationType.MATCH_FOUND,
                            "¡Nuevo match relevante en " + subject.getName() + "!",
                            "Encontramos un intercambio compatible para pasar de " + from.getCourseCode() + " a " + to.getCourseCode() + ".",
                            "/conexiones/cambio-comision",
                            peer.getUser(),
                            "match_" + request.getId(),
                            null,
                            null
                    );

                    notificationService.notifyUser(
                            peer.getUser(),
                            NotificationType.MATCH_FOUND,
                            "¡Nuevo match relevante en " + subject.getName() + "!",
                            "Encontramos un intercambio compatible para pasar de " + to.getCourseCode() + " a " + from.getCourseCode() + ".",
                            "/conexiones/cambio-comision",
                            user,
                            "match_" + peer.getId(),
                            null,
                            null
                    );
                });

        return load(googleId);
    }

    @Transactional
    public ExchangeData cancel(String googleId, Long requestId) {
        User user = requireUser(googleId);
        ExchangeRequestEntity request = requestRepository
                .findByIdAndUser_GoogleId(requestId, googleId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "La solicitud no existe"));

        if (request.getStatus() != ExchangeStatus.PENDING
                && request.getStatus() != ExchangeStatus.MATCHED) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT, "La solicitud ya no se puede cancelar");
        }

        releaseMatchAndNotifyPeer(request, user);

        request.markCancelled();
        return load(user.getGoogleId());
    }

    @Transactional
    public ExchangeData respond(String googleId, Long requestId, String decision) {
        User user = requireUser(googleId);
        ExchangeRequestEntity request = requestRepository
                .findByIdAndUser_GoogleId(requestId, googleId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "La solicitud no existe"));

        if (request.getStatus() != ExchangeStatus.MATCHED) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT, "La solicitud no tiene un match activo");
        }

        ExchangeMatchEntity match = matchRepository
                .findByRequestA_IdOrRequestB_Id(request.getId(), request.getId())
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.CONFLICT, "El match ya no existe"));
        ExchangeRequestEntity peer = match.peerOf(request);

        if ("accept".equalsIgnoreCase(decision)) {
            request.accept();
            if (peer.getAcceptedAt() != null) {
                request.markAccepted();
                peer.markAccepted();
                cancelOtherActiveRequests(request);
                cancelOtherActiveRequests(peer);

                notificationService.notifyUser(
                        user,
                        NotificationType.CONNECTION_ACCEPTED,
                        "¡Intercambio confirmado en " + request.getSubject().getName() + "!",
                        "Ambas partes aceptaron el intercambio. Ya podés consultar los datos de contacto.",
                        "/conexiones/cambio-comision",
                        peer.getUser(),
                        "match_confirmed_" + match.getId(),
                        null,
                        null
                );

                notificationService.notifyUser(
                        peer.getUser(),
                        NotificationType.CONNECTION_ACCEPTED,
                        "¡Intercambio confirmado en " + request.getSubject().getName() + "!",
                        "Ambas partes aceptaron el intercambio. Ya podés consultar los datos de contacto.",
                        "/conexiones/cambio-comision",
                        user,
                        "match_confirmed_" + match.getId(),
                        null,
                        null
                );
            } else {
                notificationService.notifyUser(
                        peer.getUser(),
                        NotificationType.MATCH_UPDATED,
                        "Actualización: tu compañero aceptó el match en " + request.getSubject().getName(),
                        "Tu compañero aceptó la propuesta de intercambio. Revisá los detalles para confirmar.",
                        "/conexiones/cambio-comision",
                        user,
                        "peer_accepted_" + match.getId(),
                        null,
                        null
                );
            }
        } else if ("reject".equalsIgnoreCase(decision)) {
            request.markRejected();
            peer.backToPending();
            matchRepository.delete(match);

            notificationService.notifyUser(
                    peer.getUser(),
                    NotificationType.MATCH_UPDATED,
                    "Actualización de match en " + request.getSubject().getName(),
                    "Tu propuesta de intercambio no prosperó y tu solicitud volvió a estado pendiente.",
                    "/conexiones/cambio-comision",
                    user,
                    "match_rejected_" + match.getId(),
                    null,
                    null
            );
        } else {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Decisión inválida");
        }

        return load(user.getGoogleId());
    }

    private ExchangeData.SubjectView toSubjectView(
            List<SectionEntity> sections,
            Map<Long, List<SectionScheduleEntity>> schedulesBySection) {
        Subject subject = sections.get(0).getSubject();
        List<ExchangeData.CommissionView> commissions = sections.stream()
                .sorted(Comparator.comparing(SectionEntity::getCourseCode))
                .map(section -> new ExchangeData.CommissionView(
                        section.getCourseCode(),
                        formatSchedule(schedulesBySection.getOrDefault(section.getId(), List.of()))))
                .toList();
        return new ExchangeData.SubjectView(subject.getId().toString(), subject.getName(), commissions);
    }

    private ExchangeData.RequestView toView(ExchangeRequestEntity request) {
        Optional<ExchangeMatchEntity> match = matchRepository
                .findByRequestA_IdOrRequestB_Id(request.getId(), request.getId());
        ExchangeRequestEntity peer = match.map(found -> found.peerOf(request)).orElse(null);

        boolean peerAcceptance = peer != null && peer.getAcceptedAt() != null;
        ExchangeData.ContactView contact = request.getStatus() == ExchangeStatus.ACCEPTED && peer != null
                ? contactOf(peer)
                : null;

        return new ExchangeData.RequestView(
                request.getId().toString(),
                request.getSubject().getId().toString(),
                request.getSubject().getName(),
                request.getFromSection().getCourseCode(),
                request.getToSection().getCourseCode(),
                request.getStatus().name().toLowerCase(Locale.ROOT),
                request.getAcceptedAt() != null,
                peerAcceptance,
                contact
        );
    }

    private ExchangeData.ContactView contactOf(ExchangeRequestEntity peer) {
        return personalDataRepository.findByUserId(peer.getUser().getId())
                .map(data -> new ExchangeData.ContactView(peer.getUser().getId(), nameOf(data), data.getInstitutionalEmail()))
                .orElse(null);
    }

    private String nameOf(PersonalData data) {
        String name = Stream.of(data.getFirstName(), data.getLastName())
                .filter(Objects::nonNull)
                .map(String::trim)
                .filter(part -> !part.isEmpty())
                .collect(Collectors.joining(" "));
        return name.isEmpty() ? "Estudiante" : name;
    }

    private String formatSchedule(List<SectionScheduleEntity> schedules) {
        if (schedules.isEmpty()) {
            return "Horario a confirmar";
        }
        return schedules.stream()
                .sorted(Comparator.comparing(SectionScheduleEntity::getDayOfWeek)
                        .thenComparing(SectionScheduleEntity::getStartTime))
                .map(schedule -> DAY_LABELS.get(schedule.getDayOfWeek())
                        + " " + schedule.getStartTime().format(TIME_FORMAT)
                        + "–" + schedule.getEndTime().format(TIME_FORMAT))
                .collect(Collectors.joining(" · "));
    }

    private void cancelOtherActiveRequests(ExchangeRequestEntity confirmed) {
        List<ExchangeRequestEntity> others = requestRepository
                .findByUser_IdAndSubject_IdAndAcademicPeriod_IdAndStatusIn(
                        confirmed.getUser().getId(),
                        confirmed.getSubject().getId(),
                        confirmed.getAcademicPeriod().getId(),
                        List.of(ExchangeStatus.PENDING, ExchangeStatus.MATCHED));
        for (ExchangeRequestEntity other : others) {
            if (Objects.equals(other.getId(), confirmed.getId())) {
                continue;
            }
            releaseMatchAndNotifyPeer(other, confirmed.getUser());
            other.markCancelled();
        }
    }

    private void releaseMatchAndNotifyPeer(ExchangeRequestEntity request, User actor) {
        matchRepository.findByRequestA_IdOrRequestB_Id(request.getId(), request.getId())
                .ifPresent(match -> {
                    ExchangeRequestEntity peer = match.peerOf(request);
                    peer.backToPending();
                    matchRepository.delete(match);

                    notificationService.notifyUser(
                            peer.getUser(),
                            NotificationType.MATCH_UPDATED,
                            "Actualización en tu solicitud de " + request.getSubject().getName(),
                            "Tu match anterior fue cancelado. Tu solicitud volvió a estado pendiente de un nuevo match.",
                            "/conexiones/cambio-comision",
                            actor,
                            "match_cancelled_" + request.getId(),
                            null,
                            null
                    );
                });
    }

    private SectionEntity resolveSection(Subject subject, AcademicPeriod period, String courseCode) {
        if (courseCode == null || courseCode.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Falta la comisión");
        }
        return sectionRepository
                .findBySubject_IdAndAcademicPeriod_IdAndCourseCode(
                        subject.getId(), period.getId(), courseCode)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "La comisión " + courseCode + " no existe para esta materia"));
    }

    private Set<Long> subjectIdsFor(User user) {
        String careerCode = user.getPersonalData() != null
                ? user.getPersonalData().getCareerCode()
                : null;
        if (careerCode == null) {
            return Set.of();
        }

        return subjectRepository.findInProgressByUserAndCareer(user.getId(), careerCode)
                .stream()
                .map(Subject::getId)
                .collect(Collectors.toSet());
    }

    private User requireUser(String googleId) {
        return userRepository.findByGoogleId(googleId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.UNAUTHORIZED, "No hay una sesión activa"));
    }

    private Long parseId(String value, String label) {
        if (value == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Falta el id de " + label);
        }
        try {
            return Long.parseLong(value);
        } catch (NumberFormatException ex) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Id de " + label + " inválido");
        }
    }
}
