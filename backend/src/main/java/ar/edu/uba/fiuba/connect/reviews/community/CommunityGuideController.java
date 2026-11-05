package ar.edu.uba.fiuba.connect.reviews.community;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import java.util.Arrays;
import java.util.List;
import static ar.edu.uba.fiuba.connect.reviews.community.GuideModel.*;

@RestController
@RequestMapping("/reviews/community")
public class CommunityGuideController {
    private final JdbcTemplate db;
    private final CommunityGuideSource source;
    private final CommunityGuideProperties properties;
    public CommunityGuideController(JdbcTemplate db, CommunityGuideSource source, CommunityGuideProperties properties) {
        this.db = db; this.source = source; this.properties = properties;
    }
    private record Offering(String subjectCode, String careerCode, String planCode, String courseCode, List<String> professors) {}
    @GetMapping
    public View get(@RequestParam long subjectId, @RequestParam(required = false) Long sectionId) {
        if (subjectId <= 0 || (sectionId != null && sectionId <= 0)) throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        var offerings = sectionId == null
            ? db.query("SELECT code,career_code,plan_code FROM academic_subjects WHERE id=?",
                (rs,row) -> new Offering(rs.getString(1),rs.getString(2),rs.getString(3),null,List.of()), subjectId)
            : db.query("""
            SELECT s.code,s.career_code,s.plan_code,cs.course_code,
                ARRAY(SELECT professor FROM section_professors WHERE section_id=cs.id ORDER BY professor) AS professors
            FROM course_sections chosen JOIN academic_subjects s ON s.id=chosen.subject_id
            JOIN course_sections cs ON cs.subject_id=s.id AND cs.course_code=chosen.course_code
            JOIN academic_periods p ON p.id=cs.academic_period_id
            WHERE chosen.id=? AND s.id=? ORDER BY p.year DESC,p.semester DESC,cs.id DESC LIMIT 1
            """, (rs,row) -> new Offering(rs.getString(1),rs.getString(2),rs.getString(3),rs.getString(4),
                Arrays.asList((String[]) rs.getArray("professors").getArray())), sectionId, subjectId);
        if (offerings.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        Offering offering = offerings.getFirst();
        if (!properties.getCareerCode().equals(offering.careerCode()) || !properties.getPlanCode().equals(offering.planCode()))
            return new View("available", null, properties.sourceUrl(), "unsupported_plan", null, null);
        Snapshot snapshot = source.read();
        if (snapshot.document() == null) return new View("unavailable", snapshot.fetchedAt(), properties.sourceUrl(), "unavailable", null, null);
        if (sectionId == null) {
            var subjects = GuideMatcher.subjects(snapshot.document(), offering.subjectCode(), properties);
            if (subjects.size() != 1)
                return new View(snapshot.status(), snapshot.fetchedAt(), properties.sourceUrl(),
                    subjects.isEmpty() ? "subject_not_found" : "ambiguous_subject", null, null);
            Subject subject = subjects.getFirst();
            return new View(snapshot.status(), snapshot.fetchedAt(), properties.sourceUrl(),
                "subject_overview", subject.general(), null, subject.chairs());
        }
        var match = GuideMatcher.match(snapshot.document(), offering.subjectCode(), offering.courseCode(), offering.professors(), properties);
        return new View(snapshot.status(), snapshot.fetchedAt(), properties.sourceUrl(), match.status(), match.general(), match.chair());
    }
}
