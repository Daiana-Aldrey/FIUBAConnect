package ar.edu.uba.fiuba.connect.calendar.application;

import ar.edu.uba.fiuba.connect.calendar.api.CalendarDtos;
import ar.edu.uba.fiuba.connect.calendar.domain.*;
import ar.edu.uba.fiuba.connect.calendar.infrastructure.*;
import ar.edu.uba.fiuba.connect.notification.application.NotificationService;
import ar.edu.uba.fiuba.connect.user.domain.User;
import ar.edu.uba.fiuba.connect.user.infrastructure.UserRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.text.Normalizer;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Set;

@Service
public class CalendarService {
    private static final String DEFAULT_COLOR = "#000000";
    // Categorías que se listan en "Eventos y oportunidades"
    public static final Set<String> OPPORTUNITY_CATEGORIES = Set.of("CHARLAS", "TALLERES", "ACTIVIDADES");
    private static final Comparator<AcademicEvent> CHRONOLOGICAL = Comparator
            .comparing(AcademicEvent::getStartDate)
            .thenComparing(AcademicEvent::getStartTime, Comparator.nullsFirst(Comparator.naturalOrder()))
            .thenComparing(AcademicEvent::getTitle);
    private final AcademicEventRepository academicEvents;
    private final UserEventRepository events;
    private final UserRepository users;
    private final Clock clock = Clock.system(ZoneId.of("America/Argentina/Buenos_Aires"));
    private final NotificationService notificationService;

    public CalendarService(AcademicEventRepository academicEvents, UserEventRepository events,
                            UserRepository users, NotificationService notificationService) {
        this.academicEvents = academicEvents;
        this.events = events;
        this.users = users;
        this.notificationService = notificationService;
    }

    @Transactional(readOnly = true)
    public List<CalendarDtos.EventResponse> findAcademicEvents(Integer year, Integer month, String category) {
        List<AcademicEvent> events;
        if (year == null) {
            events = academicEvents.findAllByOrderByStartDateAscEndDateAsc();
        } else {
            LocalDate from = LocalDate.of(year, month == null ? 1 : month, 1);
            LocalDate to = month == null ? LocalDate.of(year, 12, 31) : from.withDayOfMonth(from.lengthOfMonth());
            events = academicEvents.findByStartDateLessThanEqualAndEndDateGreaterThanEqualOrderByStartDateAsc(to, from);
        }
        return events.stream()
                .filter(event -> category == null || category.equalsIgnoreCase(event.getCategory()))
                .map(this::academicResponse).toList();
    }

    /**
     * Charlas, talleres y actividades que todavía no terminaron, en orden cronológico.
     * {@code query} busca en título, descripción y lugar sin distinguir mayúsculas ni acentos.
     */
    @Transactional(readOnly = true)
    public List<CalendarDtos.EventResponse> findOpportunities(String query, String category) {
        String normalizedCategory = category == null || category.isBlank() ? null : category.trim().toUpperCase(Locale.ROOT);
        if (normalizedCategory != null && !OPPORTUNITY_CATEGORIES.contains(normalizedCategory)) {
            throw new CalendarException("category", "Categoría inválida");
        }
        List<String> terms = query == null ? List.of()
                : Arrays.stream(normalize(query).split("\\s+")).filter(term -> !term.isEmpty()).toList();
        return academicEvents.findByCategoryInAndEndDateGreaterThanEqual(
                        normalizedCategory == null ? OPPORTUNITY_CATEGORIES : Set.of(normalizedCategory),
                        LocalDate.now(clock)).stream()
                .filter(event -> {
                    String haystack = normalize(event.getTitle() + " " + event.getDescription() + " " + event.getLocation());
                    return terms.stream().allMatch(haystack::contains);
                })
                .sorted(CHRONOLOGICAL)
                .map(this::academicResponse).toList();
    }

    private static String normalize(String value) {
        return Normalizer.normalize(value, Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "").toLowerCase(Locale.ROOT).trim();
    }

    @Transactional
    public CalendarDtos.EventResponse createAcademic(CalendarDtos.AcademicEventRequest request) {
        validateDates(request.startDate(), request.endDate(), request.startTime(), request.endTime());
        AcademicEvent event = academicEvents.save(AcademicEvent.create(
                request.title().trim(), request.description().trim(), request.startDate(),
                request.endDate(), request.startTime(), request.endTime(),
                request.category().trim().toUpperCase(), request.location().trim()));
        return academicResponse(event);
    }

    @Transactional
    public List<CalendarDtos.EventResponse> findAgenda(String googleId) {
        User user = user(googleId);
        notificationService.checkUpcomingAgendaReminders(user);
        return events.findAllByUserIdOrderByStartDateAscEndDateAsc(user.getId()).stream()
                .map(this::eventResponse).toList();
    }

    @Transactional
    public CalendarDtos.EventResponse addToAgenda(String googleId, CalendarDtos.AgendaRequest request) {
        User user = user(googleId);
        CalendarDtos.EventResponse response;
        if (request.academicEventId() != null) {
            AcademicEvent academic = academicEvents.findById(request.academicEventId())
                    .orElseThrow(() -> new CalendarException("academicEventId", "El evento académico no existe"));
            if (events.existsByUserIdAndAcademicEventId(user.getId(), academic.getId())) {
                throw new CalendarException("academicEventId", "El evento ya está en tu agenda");
            }
            response = eventResponse(events.save(UserEvent.create(user, academic, academic.getTitle(),
                    academic.getDescription(), academic.getStartDate(), academic.getEndDate(),
                    academic.getStartTime(), academic.getEndTime(), academic.getCategory(), colorFor(academic.getCategory()))));
        } else {
            if (request.title() == null || request.title().isBlank() || request.startDate() == null
                    || request.category() == null || request.category().isBlank()) {
                throw new CalendarException("event", "Los datos del evento personal son obligatorios");
            }
            LocalDate endDate = request.endDate() == null ? request.startDate() : request.endDate();
            validateDates(request.startDate(), endDate, request.startTime(), request.endTime());
            response = eventResponse(events.save(UserEvent.create(user, null, request.title().trim(),
                    validatedDescription(request.description(), null),
                    request.startDate(), endDate, request.startTime(), request.endTime(),
                    request.category().trim().toUpperCase(),
                    request.color() == null || request.color().isBlank() ? DEFAULT_COLOR : request.color().trim())));
        }
        notificationService.checkUpcomingAgendaReminders(user);
        return response;
    }

    /** Categoría de los bloques de cursada que administra el Planificador. */
    public static final String SCHEDULE_PLAN_CATEGORY = "CURSADA";

    /**
     * Reemplaza en una sola transacción todos los bloques de cursada del usuario por los del plan elegido.
     * Si algún bloque es inválido no se toca nada (antes eran ~80 POST + DELETE sueltos desde el navegador).
     */
    @Transactional
    public List<CalendarDtos.EventResponse> replaceSchedulePlan(String googleId, CalendarDtos.SchedulePlanRequest request) {
        User user = user(googleId);
        if (request == null || request.events() == null) {
            throw new CalendarException("events", "El plan es obligatorio");
        }
        List<UserEvent> toSave = new java.util.ArrayList<>();
        for (CalendarDtos.AgendaRequest e : request.events()) {
            if (e.title() == null || e.title().isBlank() || e.startDate() == null) {
                throw new CalendarException("events", "Cada bloque del plan necesita título y fecha");
            }
            LocalDate endDate = e.endDate() == null ? e.startDate() : e.endDate();
            validateDates(e.startDate(), endDate, e.startTime(), e.endTime());
            String title = e.title().trim();
            toSave.add(UserEvent.create(user, null, title.length() > 200 ? title.substring(0, 200) : title,
                    validatedDescription(e.description(), null), e.startDate(), endDate, e.startTime(), e.endTime(),
                    SCHEDULE_PLAN_CATEGORY,
                    e.color() == null || e.color().isBlank() ? DEFAULT_COLOR : e.color().trim()));
        }
        events.deletePersonalByCategory(user.getId(), SCHEDULE_PLAN_CATEGORY);
        return events.saveAll(toSave).stream().map(this::eventResponse).toList();
    }

    @Transactional
    public void deleteFromAgenda(String googleId, Long id) {
        User user = user(googleId);
        UserEvent event = events.findByIdAndUserId(id, user.getId())
                .orElseThrow(() -> new CalendarException("id", "El evento no existe en tu agenda"));
        events.delete(event);
    }

    @Transactional
    public CalendarDtos.EventResponse updatePersonal(String googleId, Long id, CalendarDtos.AgendaRequest request) {
        User user = user(googleId);
        UserEvent event = events.findByIdAndUserId(id, user.getId())
                .orElseThrow(() -> new CalendarException("id", "El evento no existe en tu agenda"));
        if (event.getAcademicEvent() != null) {
            throw new CalendarException("id", "Los eventos académicos no se pueden editar");
        }
        if (request.title() == null || request.title().isBlank() || request.startDate() == null
                || request.category() == null || request.category().isBlank()) {
            throw new CalendarException("event", "Los datos del evento personal son obligatorios");
        }
        LocalDate endDate = request.endDate() == null ? request.startDate() : request.endDate();
        validateDates(request.startDate(), endDate, request.startTime(), request.endTime());
        event.update(request.title().trim(), validatedDescription(request.description(), event.getDescription()),
                request.startDate(), endDate, request.startTime(), request.endTime(), request.category().trim().toUpperCase(),
                request.color() == null || request.color().isBlank() ? DEFAULT_COLOR : request.color().trim());
        return eventResponse(event);
    }

    private String validatedDescription(String description, String originalDescription) {
        if (description == null) return "";
        if (description.length() > 300) {
            if (description.equals(originalDescription)) return originalDescription;
            throw new CalendarException("description", "La descripción no puede superar los 300 caracteres.");
        }
        return description.trim();
    }

    private User user(String googleId) {
        return users.findByGoogleId(googleId)
                .orElseThrow(() -> new IllegalStateException("No existe el usuario autenticado"));
    }

    private void validateDates(LocalDate start, LocalDate end, LocalTime startTime, LocalTime endTime) {
        if (start.isAfter(end)) throw new CalendarException("endDate", "La fecha desde no puede ser posterior a la fecha hasta");
        if ((startTime == null) != (endTime == null)) {
            throw new CalendarException("endTime", "Indicá la hora de inicio y la de fin, o ninguna si dura todo el día");
        }
        if (startTime != null && start.equals(end) && !startTime.isBefore(endTime)) {
            throw new CalendarException("endTime", "La hora de fin tiene que ser posterior a la de inicio");
        }
    }

    private CalendarDtos.EventResponse academicResponse(AcademicEvent e) {
        return new CalendarDtos.EventResponse(e.getId(), e.getTitle(), e.getDescription(), e.getStartDate(),
                e.getEndDate(), e.getStartTime(), e.getEndTime(), e.getCategory(), colorFor(e.getCategory()), e.getId(), e.getLocation());
    }

    private CalendarDtos.EventResponse eventResponse(UserEvent e) {
        return new CalendarDtos.EventResponse(e.getId(), e.getTitle(), e.getDescription(), e.getStartDate(),
                e.getEndDate(), e.getStartTime(), e.getEndTime(), e.getCategory(), e.getColor(),
                e.getAcademicEvent() == null ? null : e.getAcademicEvent().getId(),
                e.getAcademicEvent() == null ? null : e.getAcademicEvent().getLocation());
    }

    private String colorFor(String category) {
        return switch (category) {
            case "EXAMENES", "INTEGRADORAS" -> "#8a2d22";
            case "INSCRIPCIONES" -> "#7863b5";
            case "TRAMITES" -> "#9a663f";
            case "CHARLAS" -> "#4479ac";
            case "TALLERES" -> "#b0731f";
            default -> "#1f5a47";
        };
    }
}
