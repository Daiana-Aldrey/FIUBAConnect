package ar.edu.uba.fiuba.connect.groups.infrastructure;

import ar.edu.uba.fiuba.connect.groups.domain.JoinRequest;
import ar.edu.uba.fiuba.connect.groups.domain.JoinRequestStatus;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class JoinRequestRepository {
    private final JdbcTemplate db;

    public JoinRequestRepository(JdbcTemplate db) {
        this.db = db;
    }

    public record Target(long ownerId, boolean open, String subjectName, String courseCode, String proposal) {}

    public Optional<Target> target(long groupId) {
        return db.query("""
            SELECT g.owner_id, (g.accepting_requests AND g.member_count < g.capacity) AS open,
                   s.name AS subject_name, cs.course_code, g.proposal
            FROM work_groups g
            JOIN course_sections cs ON cs.id = g.section_id
            JOIN academic_subjects s ON s.id = cs.subject_id
            WHERE g.id = ? FOR SHARE
            """,
            (row, index) -> new Target(
                row.getLong("owner_id"),
                row.getBoolean("open"),
                row.getString("subject_name"),
                row.getString("course_code"),
                row.getString("proposal")
            ), groupId)
            .stream().findFirst();
    }

    public Optional<Long> insert(long groupId, long studentId) {
        return db.query("""
            INSERT INTO work_group_join_requests (group_id, applicant_id) VALUES (?, ?)
            ON CONFLICT (group_id, applicant_id) DO NOTHING RETURNING id
            """, (row, index) -> row.getLong("id"), groupId, studentId).stream().findFirst();
    }

    public record LockedRequest(JoinRequestStatus status, long applicantId, String subjectName, String courseCode, String proposal) {}

    public Optional<LockedRequest> lockOwnedRequest(long requestId, long ownerId) {
        return db.query("""
            SELECT r.status, r.applicant_id, s.name AS subject_name, cs.course_code, g.proposal
            FROM work_group_join_requests r
            JOIN work_groups g ON g.id = r.group_id
            JOIN course_sections cs ON cs.id = g.section_id
            JOIN academic_subjects s ON s.id = cs.subject_id
            WHERE r.id = ? AND g.owner_id = ? FOR UPDATE OF r
            """, (row, index) -> new LockedRequest(
                JoinRequestStatus.valueOf(row.getString("status")),
                row.getLong("applicant_id"),
                row.getString("subject_name"),
                row.getString("course_code"),
                row.getString("proposal")
            ), requestId, ownerId).stream().findFirst();
    }

    public boolean takeVacancy(long requestId) {
        // PostgreSQL vuelve a evaluar el límite al obtener el bloqueo de la fila.
        return db.update("""
            UPDATE work_groups SET member_count=member_count+1
            WHERE id=(SELECT group_id FROM work_group_join_requests WHERE id=?) AND member_count < capacity
            """, requestId) == 1;
    }

    public void decide(long requestId, JoinRequestStatus status) {
        db.update("UPDATE work_group_join_requests SET status=?, decided_at=now() WHERE id=?", status.name(), requestId);
    }

    private static final String LIST = """
        SELECT r.id, g.id AS group_id, g.proposal, g.member_count = g.capacity AS full, r.status, r.applicant_id, g.owner_id,
               s.name AS subject_name, cs.course_code, ap.year, ap.semester,
               ARRAY(SELECT sp.professor FROM section_professors sp WHERE sp.section_id=cs.id ORDER BY sp.professor) AS professors,
               COALESCE(NULLIF(trim(concat_ws(' ', p.first_name, p.last_name)), ''), 'Estudiante') AS applicant_name,
               COALESCE(NULLIF(trim(concat_ws(' ', op.first_name, op.last_name)), ''), 'Estudiante') AS owner_name
        FROM work_group_join_requests r JOIN work_groups g ON g.id=r.group_id
        JOIN course_sections cs ON cs.id=g.section_id
        JOIN academic_subjects s ON s.id=cs.subject_id
        JOIN academic_periods ap ON ap.id=cs.academic_period_id
        LEFT JOIN personal_data p ON p.user_id=r.applicant_id
        LEFT JOIN personal_data op ON op.user_id=g.owner_id
        """;

    public List<JoinRequest> sent(long studentId) {
        return entries(LIST + " WHERE r.applicant_id=? ORDER BY r.created_at DESC, r.id DESC", studentId);
    }

    public List<JoinRequest> received(long ownerId) {
        return entries(LIST + " WHERE g.owner_id=? ORDER BY r.created_at DESC, r.id DESC", ownerId);
    }

    private List<JoinRequest> entries(String sql, long studentId) {
        return db.query(sql, (row, index) -> new JoinRequest(row.getLong("id"), row.getLong("group_id"),
            row.getString("proposal"), row.getBoolean("full"), row.getLong("applicant_id"), row.getString("applicant_name"),
            row.getLong("owner_id"), row.getString("owner_name"), JoinRequestStatus.valueOf(row.getString("status")),
            new JoinRequest.Course(row.getString("subject_name"), row.getString("course_code"),
                Arrays.asList((String[]) row.getArray("professors").getArray()), row.getInt("year"), row.getInt("semester"))), studentId);
    }
}
