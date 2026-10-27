package ar.edu.uba.fiuba.connect.academic.api;

import ar.edu.uba.fiuba.connect.user.infrastructure.UserRepository;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

@RestController
@RequestMapping("/academic")
public class AcademicPlansController {

    private final UserRepository users;
    private final JdbcTemplate db;

    public AcademicPlansController(UserRepository users, JdbcTemplate db) {
        this.users = users;
        this.db = db;
    }

    public record PlanOption(String code, String name, boolean catalogAvailable) {}

    @GetMapping("/plans")
    public List<PlanOption> getPlans(@AuthenticationPrincipal OidcUser user) {
        var student = users.findByGoogleId(user.getSubject())
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "Usuario no encontrado"));

        String career = student.getPersonalData().getCareerCode();
        if (career == null) return List.of();

        return db.query("""
                SELECT p.code, p.name,
                       EXISTS (
                           SELECT 1 FROM academic_catalog_reviews r
                           WHERE r.career_code = p.career_code
                             AND r.plan_code = p.code
                             AND r.verified
                       ) AS catalog_available
                FROM academic_plans p
                WHERE p.career_code = ?
                  AND p.code <> 'unassigned'
                  AND p.enabled
                ORDER BY p.code DESC
                """,
                (rs, row) -> new PlanOption(
                        rs.getString("code"),
                        rs.getString("name"),
                        rs.getBoolean("catalog_available")),
                career);
    }
}
