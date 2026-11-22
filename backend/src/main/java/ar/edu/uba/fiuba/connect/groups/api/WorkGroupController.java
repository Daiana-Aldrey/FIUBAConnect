package ar.edu.uba.fiuba.connect.groups.api;

import ar.edu.uba.fiuba.connect.groups.domain.OwnedPublication;
import ar.edu.uba.fiuba.connect.groups.application.WorkGroupService;
import ar.edu.uba.fiuba.connect.reviews.ReviewsData.SubjectOption;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/work-groups")
public class WorkGroupController {
    private final WorkGroupService groups;

    public WorkGroupController(WorkGroupService groups) {
        this.groups = groups;
    }

    public record Publication(@NotNull @Positive Long subjectId, @NotNull @Positive Long sectionId,
                              @NotNull @Positive Integer memberCount, @NotNull @Positive Integer capacity,
                              @NotBlank @Size(max = 300, message = "La descripción no puede superar los 300 caracteres.") String proposal,
                              String availability) {}

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public WorkGroupService.Group publish(@AuthenticationPrincipal OidcUser user,
                                          @Valid @RequestBody Publication publication) {
        return groups.publish(user.getSubject(), publication.subjectId(), publication.sectionId(),
            publication.memberCount(), publication.capacity(), publication.proposal(), publication.availability());
    }

    @PostMapping("/{id}/complete")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void complete(@AuthenticationPrincipal OidcUser user, @PathVariable @Positive long id) {
        groups.complete(user.getSubject(), id);
    }

    @GetMapping("/mine")
    public List<OwnedPublication> mine(@AuthenticationPrincipal OidcUser user) {
        return groups.mine(user.getSubject());
    }

    @GetMapping("/subjects")
    public List<SubjectOption> subjects(@AuthenticationPrincipal OidcUser user) {
        return groups.subjects(user.getSubject());
    }

    @GetMapping
    public List<WorkGroupService.Group> list(@AuthenticationPrincipal OidcUser user,
                                             @RequestParam @Positive long subjectId,
                                             @RequestParam @Positive long sectionId) {
        return groups.list(user.getSubject(), subjectId, sectionId);
    }

    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<Map<String, String>> handleStatusException(ResponseStatusException ex) {
        String message = ex.getReason() != null && !ex.getReason().isBlank()
                ? ex.getReason()
                : "No se pudo completar la operación.";
        return ResponseEntity.status(ex.getStatusCode()).body(Map.of("message", message));
    }
}
