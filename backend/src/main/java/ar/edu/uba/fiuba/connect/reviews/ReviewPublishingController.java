package ar.edu.uba.fiuba.connect.reviews;

import ar.edu.uba.fiuba.connect.activity.application.ActivityService;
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
import java.util.HashMap;
import java.util.Map;

@RestController
@RequestMapping("/reviews")
public class ReviewPublishingController {
    private final JdbcTemplate db;
    private final ActivityService activityService;

    public ReviewPublishingController(JdbcTemplate db, ActivityService activityService) {
        this.db = db;
        this.activityService = activityService;
    }

    public record Draft(@NotNull @Positive Long subjectId, @NotNull @Positive Long sectionId,
        @NotNull @Min(1) @Max(5) Integer rating,
        @Min(1) @Max(5) Integer explanations, @Min(1) @Max(5) Integer workload,
        @Min(1) @Max(5) Integer material, @Min(1) @Max(5) Integer organization,
        @Size(max=3000) String comment) {}
    public record Published(long id) {}

    private record SectionContext(long id, String courseCode, String subjectCode, String subjectName) {}

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Transactional
    public Published publish(@AuthenticationPrincipal OidcUser principal, @Valid @RequestBody Draft draft) {
        if (principal == null) throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
        var users = db.query("SELECT id FROM users WHERE google_id=?", (rs,row) -> rs.getLong(1), principal.getSubject());
        if (users.isEmpty()) throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Usuario no registrado");
        long userId = users.getFirst();
        var sections = db.query("""
            SELECT cs.id, cs.course_code, s.code AS subject_code, s.name AS subject_name
            FROM course_sections cs
            JOIN academic_periods p ON p.id=cs.academic_period_id
            JOIN academic_subjects s ON s.id=cs.subject_id
            WHERE cs.id=? AND cs.subject_id=? AND p.start_date <= ?
            """, (rs, row) -> new SectionContext(
                rs.getLong("id"),
                rs.getString("course_code"),
                rs.getString("subject_code"),
                rs.getString("subject_name")),
            draft.sectionId(), draft.subjectId(),
            LocalDate.now(ZoneId.of("America/Argentina/Buenos_Aires")));
        if (sections.isEmpty()) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Comisión o período inválido");
        SectionContext ctx = sections.getFirst();
        String cleanComment = draft.comment() == null ? "" : draft.comment().strip();
        var inserted = db.query("""
            INSERT INTO section_reviews (section_id,author_id,rating,explanations,workload,material,organization,comment)
            VALUES (?,?,?,?,?,?,?,?) ON CONFLICT (section_id,author_id) DO NOTHING RETURNING id
            """, (rs,row) -> rs.getLong(1), draft.sectionId(), userId, draft.rating(),
            draft.explanations(), draft.workload(), draft.material(), draft.organization(), cleanComment);
        if (inserted.isEmpty()) throw new ResponseStatusException(HttpStatus.CONFLICT, "Ya publicaste una review para esta comisión y período");
        long reviewId = inserted.getFirst();

        var professors = db.query(
            "SELECT professor FROM section_professors WHERE section_id=? ORDER BY professor",
            (rs, row) -> rs.getString(1), draft.sectionId());
        String targetTitle = ReviewsData.sectionTitle(ctx.courseCode(), professors);

        Map<String, Object> metadata = new HashMap<>();
        metadata.put("subject_name", ctx.subjectName());
        metadata.put("subject_id", draft.subjectId());
        metadata.put("section_id", draft.sectionId());
        metadata.put("course_code", ctx.courseCode());
        metadata.put("target_title", targetTitle);
        metadata.put("rating", draft.rating());
        if (cleanComment.isEmpty()) {
            metadata.put("quote_preview", "Valoración general: " + draft.rating() + "/5");
            metadata.put("full_body", "Publicaste una reseña en " + ctx.subjectName() + " (" + targetTitle + ") con valoración " + draft.rating() + "/5.");
        } else {
            String preview = cleanComment.length() > 220 ? cleanComment.substring(0, 219).trim() + "…" : cleanComment;
            metadata.put("quote_preview", "★ " + draft.rating() + "/5 · " + preview);
            metadata.put("full_body", "Valoración general: " + draft.rating() + "/5\n\n" + cleanComment);
        }
        activityService.logActivity(userId, "REVIEW_PUBLISHED", "SECTION_REVIEW", reviewId, ctx.subjectCode(), metadata);

        return new Published(reviewId);
    }
}
