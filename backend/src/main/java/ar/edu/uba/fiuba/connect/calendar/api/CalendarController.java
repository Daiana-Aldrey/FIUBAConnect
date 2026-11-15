package ar.edu.uba.fiuba.connect.calendar.api;

import ar.edu.uba.fiuba.connect.calendar.application.CalendarService;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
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
@Tag(name = "Calendario y agenda")
public class CalendarController {
    private final CalendarService service;
    private final Environment environment;

    public CalendarController(CalendarService service, Environment environment) {
        this.service = service;
        this.environment = environment;
    }

    @GetMapping("/academic-events")
    public List<CalendarDtos.EventResponse> academicEvents(
            @RequestParam(required = false) Integer year,
            @RequestParam(required = false) Integer month,
            @RequestParam(required = false) String category) {
        if (month != null && (month < 1 || month > 12)) throw new IllegalArgumentException("Mes inválido");
        return service.findAcademicEvents(year, month, category);
    }

    @GetMapping("/academic-events/opportunities")
    public List<CalendarDtos.EventResponse> opportunities(
            @RequestParam(required = false) String q,
            @RequestParam(required = false) String category) {
        return service.findOpportunities(q, category);
    }

    @PostMapping("/academic-events")
    public ResponseEntity<CalendarDtos.EventResponse> createAcademic(
            @Valid @RequestBody CalendarDtos.AcademicEventRequest request) {
        if (!environment.acceptsProfiles(Profiles.of("dev"))) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Creación de eventos académicos solo disponible en entorno de desarrollo");
        }
        return ResponseEntity.status(HttpStatus.CREATED).body(service.createAcademic(request));
    }

    @GetMapping("/agenda")
    public List<CalendarDtos.EventResponse> agenda(@AuthenticationPrincipal OidcUser user) {
        return service.findAgenda(user.getSubject());
    }

    @PostMapping("/agenda")
    public ResponseEntity<CalendarDtos.EventResponse> add(
            @AuthenticationPrincipal OidcUser user, @RequestBody CalendarDtos.AgendaRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.addToAgenda(user.getSubject(), request));
    }

    @PutMapping("/agenda/schedule-plan")
    public List<CalendarDtos.EventResponse> replaceSchedulePlan(
            @AuthenticationPrincipal OidcUser user, @Valid @RequestBody CalendarDtos.SchedulePlanRequest request) {
        return service.replaceSchedulePlan(user.getSubject(), request);
    }

    @DeleteMapping("/agenda/{id}")
    public ResponseEntity<Void> delete(@AuthenticationPrincipal OidcUser user, @PathVariable Long id) {
        service.deleteFromAgenda(user.getSubject(), id);
        return ResponseEntity.noContent().build();
    }

    @PatchMapping("/agenda/{id}")
    public CalendarDtos.EventResponse update(
            @AuthenticationPrincipal OidcUser user, @PathVariable Long id,
            @RequestBody CalendarDtos.AgendaRequest request) {
        return service.updatePersonal(user.getSubject(), id, request);
    }
}
