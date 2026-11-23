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

@RestController
@RequestMapping("/reviews")
public class ReviewEditingController {
    private final JdbcTemplate db;
    public ReviewEditingController(JdbcTemplate db) { this.db = db; }

    public record Changes(@NotNull @Min(1) @Max(5) Integer rating,
        @Min(1) @Max(5) Integer explanations, @Min(1) @Max(5) Integer workload,
        @Min(1) @Max(5) Integer material, @Min(1) @Max(5) Integer organization,
        @Size(max=3000) String comment) {}

    @PutMapping("/{reviewId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Transactional
    public void update(@PathVariable long reviewId, @AuthenticationPrincipal OidcUser principal,
            @Valid @RequestBody Changes changes) {
        if (principal == null) throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
        // La autoría se verifica en el UPDATE: el cliente no puede elegir otro autor ni otra cursada.
        int updated = db.update("""
            UPDATE section_reviews SET rating=?,explanations=?,workload=?,material=?,organization=?,comment=?
            WHERE id=? AND author_id=(SELECT id FROM users WHERE google_id=?)
            """, changes.rating(), changes.explanations(), changes.workload(), changes.material(),
            changes.organization(), changes.comment() == null ? "" : changes.comment().strip(), reviewId, principal.getSubject());
        if (updated == 0) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Review no disponible para editar");
    }
    @DeleteMapping("/{reviewId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Transactional
    public void delete(@PathVariable long reviewId, @AuthenticationPrincipal OidcUser principal) {
        if (principal == null) throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
        int deleted = db.update("""
            DELETE FROM section_reviews
            WHERE id=? AND author_id=(SELECT id FROM users WHERE google_id=?)
            """, reviewId, principal.getSubject());
        if (deleted == 0) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Review no disponible para eliminar");
        db.update("DELETE FROM activity_log WHERE action_type='REVIEW_PUBLISHED' AND target_type='SECTION_REVIEW' AND target_id=?", reviewId);
    }
}
