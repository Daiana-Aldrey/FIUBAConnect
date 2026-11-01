package ar.edu.uba.fiuba.connect.reviews;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import java.time.LocalDate;
import java.time.ZoneId;

@RestController
@RequestMapping("/reviews")
public class ReviewPublishingController {
    private final JdbcTemplate db;
    public ReviewPublishingController(JdbcTemplate db) { this.db = db; }

    public record Draft(@NotNull @Positive Long subjectId, @NotNull @Positive Long sectionId,
        @NotNull @Min(1) @Max(5) Integer rating,
        @Min(1) @Max(5) Integer explanations, @Min(1) @Max(5) Integer workload,
        @Min(1) @Max(5) Integer material, @Min(1) @Max(5) Integer organization,
        @Size(max=3000) String comment) {}
    public record Published(long id) {}

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Transactional
    public Published publish(@AuthenticationPrincipal OidcUser principal, @Valid @RequestBody Draft draft) {
        if (principal == null) throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
        var users = db.query("SELECT id FROM users WHERE google_id=?", (rs,row) -> rs.getLong(1), principal.getSubject());
        if (users.isEmpty()) throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Usuario no registrado");
        var sections = db.query("""
            SELECT cs.id FROM course_sections cs JOIN academic_periods p ON p.id=cs.academic_period_id
            WHERE cs.id=? AND cs.subject_id=? AND p.start_date <= ?
            """, (rs,row) -> rs.getLong(1), draft.sectionId(), draft.subjectId(),
            LocalDate.now(ZoneId.of("America/Argentina/Buenos_Aires")));
        if (sections.isEmpty()) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Comisión o período inválido");
        var inserted = db.query("""
            INSERT INTO section_reviews (section_id,author_id,rating,explanations,workload,material,organization,comment)
            VALUES (?,?,?,?,?,?,?,?) ON CONFLICT (section_id,author_id) DO NOTHING RETURNING id
            """, (rs,row) -> rs.getLong(1), draft.sectionId(), users.getFirst(), draft.rating(),
            draft.explanations(), draft.workload(), draft.material(), draft.organization(), draft.comment() == null ? "" : draft.comment().strip());
        if (inserted.isEmpty()) throw new ResponseStatusException(HttpStatus.CONFLICT, "Ya publicaste una review para esta comisión y período");
        return new Published(inserted.getFirst());
    }
}
