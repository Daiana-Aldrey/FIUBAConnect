package ar.edu.uba.fiuba.connect.reviews;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import static ar.edu.uba.fiuba.connect.reviews.ReviewsData.*;

@Service
@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
public class ReviewsService {
    private final JdbcTemplate db;
    public ReviewsService(JdbcTemplate db) { this.db = db; }

    public List<SubjectOption> subjects() {
        return db.query("""
            SELECT s.id, s.code, s.name, c.name AS career, p.name AS plan
            FROM academic_subjects s JOIN careers c ON c.code=s.career_code
            JOIN academic_plans p ON p.career_code=s.career_code AND p.code=s.plan_code
            WHERE EXISTS (SELECT 1 FROM course_sections cs WHERE cs.subject_id=s.id)
            ORDER BY s.name, c.name, p.name, s.id
            """, (rs, row) -> new SubjectOption(rs.getLong("id"), rs.getString("code"), rs.getString("name"), rs.getString("career"), rs.getString("plan")));
    }

    public List<SectionOption> sections(long subjectId) {
        record SectionRow(long id, String code, Period period, List<String> professors, long reviewCount, Double rating) {}
        var rows = db.query("""
            WITH latest AS (
                SELECT DISTINCT ON (cs.course_code) cs.id, cs.course_code, p.year, p.semester,
                  ARRAY(SELECT sp.professor FROM section_professors sp WHERE sp.section_id=cs.id ORDER BY sp.professor) AS professors
                FROM course_sections cs JOIN academic_periods p ON p.id=cs.academic_period_id
                WHERE cs.subject_id=?
                ORDER BY cs.course_code, p.year DESC, p.semester DESC, cs.id DESC
            ),
            stats AS (
                SELECT cs.course_code,
                       count(r.id) AS review_count,
                       avg(r.rating)::float8 AS rating
                FROM course_sections cs
                LEFT JOIN section_reviews r ON r.section_id = cs.id
                WHERE cs.subject_id=?
                GROUP BY cs.course_code
            )
            SELECT l.id, l.course_code, l.year, l.semester, l.professors,
                   COALESCE(s.review_count, 0) AS review_count, s.rating
            FROM latest l
            LEFT JOIN stats s ON s.course_code = l.course_code
            ORDER BY (s.rating IS NULL) ASC, s.rating DESC, COALESCE(s.review_count, 0) DESC, l.course_code ASC
            """, (rs, row) -> new SectionRow(
                rs.getLong("id"),
                rs.getString("course_code"),
                new Period(rs.getInt("year"), rs.getInt("semester")),
                java.util.Arrays.asList((String[]) rs.getArray("professors").getArray()),
                rs.getLong("review_count"),
                (Double) rs.getObject("rating")
            ), subjectId, subjectId);

        if (rows.isEmpty()) return List.of();

        String placeholders = String.join(",", Collections.nCopies(rows.size(), "?"));
        Object[] sectionIds = rows.stream().map(SectionRow::id).toArray();
        Map<Long, List<Schedule>> schedulesBySection = new HashMap<>();
        db.query("""
            SELECT section_id, day_of_week, start_time, end_time, class_type
            FROM section_schedules
            WHERE section_id IN (""" + placeholders + """
            )
            ORDER BY section_id,
                     CASE day_of_week
                       WHEN 'LUN' THEN 1 WHEN 'MONDAY' THEN 1
                       WHEN 'MAR' THEN 2 WHEN 'TUESDAY' THEN 2
                       WHEN 'MIE' THEN 3 WHEN 'WEDNESDAY' THEN 3
                       WHEN 'JUE' THEN 4 WHEN 'THURSDAY' THEN 4
                       WHEN 'VIE' THEN 5 WHEN 'FRIDAY' THEN 5
                       WHEN 'SAB' THEN 6 WHEN 'SATURDAY' THEN 6
                       ELSE 7
                     END,
                     start_time, id
            """, rs -> {
            long secId = rs.getLong("section_id");
            schedulesBySection.computeIfAbsent(secId, k -> new ArrayList<>()).add(new Schedule(
                rs.getString("day_of_week"),
                rs.getTime("start_time").toLocalTime().toString(),
                rs.getTime("end_time").toLocalTime().toString(),
                rs.getString("class_type")
            ));
        }, sectionIds);

        return rows.stream()
            .map(r -> new SectionOption(
                r.id(), r.code(), r.period(), r.professors(), r.reviewCount(), r.rating(),
                schedulesBySection.getOrDefault(r.id(), List.of())))
            .toList();
    }

    public record SectionPeriod(long sectionId, Period period) {}

    public List<SectionPeriod> periods(long subjectId, long sectionId) {
        return db.query("""
            SELECT cs.id,p.year,p.semester FROM course_sections cs
            JOIN academic_periods p ON p.id=cs.academic_period_id
            WHERE cs.subject_id=? AND cs.course_code=(
                SELECT course_code FROM course_sections WHERE id=? AND subject_id=cs.subject_id)
              AND p.start_date <= ?
            ORDER BY p.year DESC,p.semester DESC,cs.id DESC
            """, (rs,row) -> new SectionPeriod(rs.getLong(1), new Period(rs.getInt(2),rs.getInt(3))),
            subjectId, sectionId, LocalDate.now(ZoneId.of("America/Argentina/Buenos_Aires")));
    }

    public Result load(long subjectId, long sectionId, String sort, int page, int size, String googleId) {
        if (subjectId <= 0 || sectionId <= 0 || page < 0 || size < 1 || size > 50
                || !(sort.equals("recent") || sort.equals("rating"))) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Filtros de reviews inválidos");
        }
        var sectionIds = db.query("""
            SELECT cs.id FROM course_sections cs JOIN academic_periods p ON p.id=cs.academic_period_id
            WHERE cs.subject_id=? AND cs.course_code=(SELECT course_code FROM course_sections WHERE id=? AND subject_id=cs.subject_id)
            ORDER BY p.year DESC,p.semester DESC,cs.id DESC LIMIT 1
            """, (rs, row) -> rs.getLong(1), subjectId, sectionId);
        if (sectionIds.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "No existe esa cátedra para la materia");
        sectionId = sectionIds.getFirst();
        var professors = db.query("SELECT professor FROM section_professors WHERE section_id=? ORDER BY professor", (rs, row) -> rs.getString(1), sectionId);
        var schedules = db.query("""
            SELECT day_of_week,start_time,end_time,class_type FROM section_schedules WHERE section_id=?
            ORDER BY CASE day_of_week WHEN 'LUN' THEN 1 WHEN 'MAR' THEN 2 WHEN 'MIE' THEN 3 WHEN 'JUE' THEN 4 WHEN 'VIE' THEN 5 ELSE 6 END,start_time,id
            """, (rs, row) -> new Schedule(rs.getString(1), rs.getTime(2).toLocalTime().toString(), rs.getTime(3).toLocalTime().toString(), rs.getString(4)), sectionId);
        var section = db.queryForObject("""
            SELECT cs.course_code,cs.campus,p.year,p.semester FROM course_sections cs
            JOIN academic_periods p ON p.id=cs.academic_period_id WHERE cs.id=?
            """, (rs, row) -> new Section(rs.getString(1), new Period(rs.getInt(3), rs.getInt(4)), rs.getString(2), professors, schedules), sectionId);
        var summary = db.queryForObject("""
            SELECT count(*) AS count,avg(r.rating)::float8 AS rating,avg(r.explanations)::float8 AS explanations,
                avg(r.workload)::float8 AS workload,avg(r.material)::float8 AS material,avg(r.organization)::float8 AS organization
            FROM section_reviews r JOIN course_sections cs ON cs.id=r.section_id WHERE cs.subject_id=? AND cs.course_code=?
            """, (rs, row) -> new Summary(rs.getLong("count"), (Double) rs.getObject("rating"), (Double) rs.getObject("explanations"),
                (Double) rs.getObject("workload"), (Double) rs.getObject("material"), (Double) rs.getObject("organization")), subjectId, section.code());
        // El orden es una constante de la aplicación, nunca SQL recibido del cliente.
        String order = sort.equals("rating") ? "r.rating DESC,p.year DESC,p.semester DESC,r.created_at DESC,r.id DESC" : "p.year DESC,p.semester DESC,r.created_at DESC,r.id DESC";
        LocalDate today = LocalDate.now(ZoneId.of("America/Argentina/Buenos_Aires"));
        long maxOldSemester = ReviewAge.maxOldSemesterIndex(today);
        String selectSql = """
            SELECT r.id,r.author_id,r.rating,r.comment,r.created_at,p.year,p.semester,
              r.explanations,r.workload,r.material,r.organization,
              EXISTS (SELECT 1 FROM users u WHERE u.id=r.author_id AND u.google_id=?) AS mine,
              coalesce(nullif(trim(pd.first_name),''),'Estudiante') ||
                CASE WHEN nullif(trim(pd.last_name),'') IS NULL THEN '' ELSE ' ' || left(trim(pd.last_name),1) || '.' END AS author
            FROM section_reviews r JOIN course_sections cs ON cs.id=r.section_id
            JOIN academic_periods p ON p.id=cs.academic_period_id LEFT JOIN personal_data pd ON pd.user_id=r.author_id
            """;
        org.springframework.jdbc.core.RowMapper<Review> reviewMapper = (rs, row) -> new Review(
            rs.getLong("id"), rs.getLong("author_id"), rs.getString("author"),
            new Period(rs.getInt("year"), rs.getInt("semester")),
            rs.getInt("rating"), rs.getString("comment"),
            ReviewAge.isOld(rs.getInt("year"), rs.getInt("semester"), today),
            rs.getObject("created_at", OffsetDateTime.class), rs.getBoolean("mine"),
            rs.getObject("explanations", Integer.class), rs.getObject("workload", Integer.class),
            rs.getObject("material", Integer.class), rs.getObject("organization", Integer.class));
        var reviews = db.query(selectSql + " WHERE cs.subject_id=? AND cs.course_code=? ORDER BY (CASE WHEN (p.year * 2 + p.semester) <= ? THEN 1 ELSE 0 END) ASC, " + order + " LIMIT ? OFFSET ?",
            reviewMapper, googleId, subjectId, section.code(), maxOldSemester, size, (long) page * size);
        var oldReviews = db.query(selectSql + " WHERE cs.subject_id=? AND cs.course_code=? AND (p.year * 2 + p.semester) <= ? ORDER BY " + order,
            reviewMapper, googleId, subjectId, section.code(), maxOldSemester);
        return new Result(section, summary, reviews, oldReviews, page, size, ReviewAge.OLD_AFTER_SEMESTERS);
    }
}
