package ar.edu.uba.fiuba.connect.groups.infrastructure;

import ar.edu.uba.fiuba.connect.groups.domain.WorkGroup;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class WorkGroupRepository {
    private final JdbcTemplate db;

    public WorkGroupRepository(JdbcTemplate db) {
        this.db = db;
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
