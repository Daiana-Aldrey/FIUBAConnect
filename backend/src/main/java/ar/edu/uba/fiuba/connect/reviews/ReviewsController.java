package ar.edu.uba.fiuba.connect.reviews;

import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.*;
import java.util.List;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import static ar.edu.uba.fiuba.connect.reviews.ReviewsData.*;

@RestController
@RequestMapping("/reviews")
@Tag(name = "Reviews de cátedras", description = "Consulta de opiniones comunitarias e información de la oferta académica")
public class ReviewsController {
    private final ReviewsService service;
    public ReviewsController(ReviewsService service) { this.service = service; }
    @GetMapping("/subjects") public List<SubjectOption> subjects() { return service.subjects(); }
    @GetMapping("/subjects/{subjectId}/sections") public List<SectionOption> sections(@PathVariable long subjectId) { return service.sections(subjectId); }
    @GetMapping("/subjects/{subjectId}/sections/{sectionId}/periods")
    public List<ReviewsService.SectionPeriod> periods(@PathVariable long subjectId, @PathVariable long sectionId) {
        return service.periods(subjectId, sectionId);
    }
    @GetMapping public Result load(@RequestParam long subjectId, @RequestParam long sectionId,
            @RequestParam(defaultValue="recent") String sort, @RequestParam(defaultValue="0") int page,
            @RequestParam(defaultValue="10") int size, @AuthenticationPrincipal OidcUser principal) {
        return service.load(subjectId, sectionId, sort, page, size, principal == null ? null : principal.getSubject());
    }
}
