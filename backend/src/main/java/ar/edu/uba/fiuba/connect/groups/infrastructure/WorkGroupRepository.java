package ar.edu.uba.fiuba.connect.groups.infrastructure;

import ar.edu.uba.fiuba.connect.groups.domain.OwnedPublication;
import ar.edu.uba.fiuba.connect.groups.domain.WorkGroup;
import ar.edu.uba.fiuba.connect.reviews.ReviewsData.SubjectOption;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class WorkGroupRepository {
    private final JdbcTemplate db;

    public WorkGroupRepository(JdbcTemplate db) {
        this.db = db;
    }

    public List<SubjectOption> findInProgressSubjects(long userId) {
        return db.query("""
            SELECT s.id, s.code, s.name, c.name AS career, p.name AS plan
            FROM academic_subjects s
            JOIN careers c ON c.code = s.career_code
            JOIN academic_plans p ON p.career_code = s.career_code AND p.code = s.plan_code
            JOIN academic_subject_courses asc_cur
              ON asc_cur.career_code = s.career_code
             AND asc_cur.plan_code = s.plan_code
             AND asc_cur.subject_code = s.code
            LEFT JOIN academic_profiles ap
              ON ap.user_id = asc_cur.user_id
             AND ap.career_code = asc_cur.career_code
            WHERE asc_cur.user_id = ?
              AND asc_cur.state = 'IN_PROGRESS'
              AND (ap.plan_code IS NULL OR asc_cur.plan_code = ap.plan_code)
              AND p.enabled
              AND EXISTS (SELECT 1 FROM course_sections cs WHERE cs.subject_id = s.id)
            ORDER BY s.name, c.name, p.name, s.id
            """, (rs, row) -> new SubjectOption(
                rs.getLong("id"),
                rs.getString("code"),
                rs.getString("name"),
                rs.getString("career"),
                rs.getString("plan")), userId);
    }

    public boolean isSubjectInProgress(long userId, long subjectId) {
        return Boolean.TRUE.equals(db.queryForObject("""
            SELECT EXISTS (
                SELECT 1
                FROM academic_subjects s
                JOIN academic_subject_courses asc_cur
                  ON asc_cur.career_code = s.career_code
                 AND asc_cur.plan_code = s.plan_code
                 AND asc_cur.subject_code = s.code
                LEFT JOIN academic_profiles ap
                  ON ap.user_id = asc_cur.user_id
                 AND ap.career_code = asc_cur.career_code
                WHERE s.id = ?
                  AND asc_cur.user_id = ?
                  AND asc_cur.state = 'IN_PROGRESS'
                  AND (ap.plan_code IS NULL OR asc_cur.plan_code = ap.plan_code)
            )
            """, Boolean.class, subjectId, userId));
    }

    public boolean sectionExists(long subjectId, long sectionId) {
        return Boolean.TRUE.equals(db.queryForObject(
            "SELECT EXISTS (SELECT 1 FROM course_sections WHERE id = ? AND subject_id = ?)",
            Boolean.class, sectionId, subjectId));
    }

    public WorkGroup create(long subjectId, long sectionId, long ownerId, int memberCount, int capacity, String proposal, String availability) {
        long id = db.queryForObject("""
            INSERT INTO work_groups (section_id, owner_id, member_count, capacity, proposal, availability)
            VALUES (?, ?, ?, ?, ?, ?) RETURNING id
            """, Long.class, sectionId, ownerId, memberCount, capacity, proposal, availability);
        return new WorkGroup(id, subjectId, sectionId, ownerId, memberCount, capacity, proposal, availability);
    }

    public boolean markComplete(long id, long owner) {
        return db.update("UPDATE work_groups SET member_count = capacity WHERE id = ? AND owner_id = ?", id, owner) == 1;
    }

    public List<OwnedPublication> findOwned(long owner) {
        return db.query("""
            SELECT g.id, s.name, cs.course_code, p.year, p.semester, g.member_count, g.capacity, g.proposal, g.availability
            FROM work_groups g
            JOIN course_sections cs ON cs.id = g.section_id
            JOIN academic_subjects s ON s.id = cs.subject_id
            JOIN academic_periods p ON p.id = cs.academic_period_id
            WHERE g.owner_id = ? AND g.accepting_requests
            ORDER BY g.created_at DESC, g.id DESC
            """, (row, index) -> new OwnedPublication(row.getLong("id"), row.getString("name"), row.getString("course_code"),
                row.getInt("year"), row.getInt("semester"), row.getInt("member_count"), row.getInt("capacity"),
                row.getString("proposal"), row.getString("availability"), true), owner);
    }

    public List<WorkGroup> findVisible(long subjectId, long sectionId, long viewerId) {
        return db.query("""
            SELECT id, owner_id, member_count, capacity, proposal, availability
            FROM work_groups g
            WHERE g.section_id = ? AND g.accepting_requests
              AND (g.member_count < g.capacity OR g.owner_id = ? OR EXISTS (
                  SELECT 1 FROM work_group_join_requests r WHERE r.group_id = g.id AND r.applicant_id = ?
              ))
            ORDER BY created_at DESC, id DESC
            """, (row, index) -> new WorkGroup(row.getLong("id"), subjectId, sectionId, row.getLong("owner_id"),
                row.getInt("member_count"), row.getInt("capacity"), row.getString("proposal"), row.getString("availability")), sectionId, viewerId, viewerId);
    }
}
