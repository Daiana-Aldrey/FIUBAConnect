package ar.edu.uba.fiuba.connect.forum.api;

import org.junit.jupiter.api.Test;
import java.sql.ResultSet;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.ZoneOffset;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ForumPostMapperTest {
    private ResultSet row() throws Exception {
        var rs = mock(ResultSet.class);
        when(rs.getLong("id")).thenReturn(42L);
        when(rs.getString("type")).thenReturn("MATERIAL");
        when(rs.getString("title")).thenReturn("Apunte");
        when(rs.getString("excerpt")).thenReturn("Resumen");
        when(rs.getTimestamp("created_at")).thenReturn(Timestamp.from(Instant.parse("2026-11-01T12:00:00Z")));
        when(rs.getString("subject_code")).thenReturn("CB100");
        when(rs.getString("subject_name")).thenReturn("Algoritmos");
        when(rs.getLong("author_id")).thenReturn(7L);
        when(rs.getString("first_name")).thenReturn("Ana");
        when(rs.getString("last_name")).thenReturn("Perez");
        when(rs.getInt("comments_count")).thenReturn(2);
        when(rs.getInt("likes_count")).thenReturn(3);
        when(rs.getInt("dislikes_count")).thenReturn(1);
        when(rs.getString("vote_by_me")).thenReturn("LIKE");
        return rs;
    }

    @Test void preservesPublicSummaryWithNullableJoins() throws Exception {
        var dto = ForumPostMapper.summary(row(), 0);
        assertEquals(42L, dto.id()); assertEquals("MATERIAL", dto.type());
        assertEquals("Apunte", dto.title()); assertEquals("Resumen", dto.excerpt());
        assertEquals("Ana Perez", dto.author().name()); assertEquals(7L, dto.author().id());
        assertEquals("CB100", dto.subject().code()); assertNull(dto.professorship()); assertNull(dto.topic());
        assertEquals(2, dto.comments_count()); assertEquals(3, dto.likes_count());
        assertEquals(1, dto.dislikes_count()); assertEquals("LIKE", dto.vote_by_me());
        assertEquals(ZoneOffset.UTC, dto.created_at().getOffset());
    }

    @Test void preservesJoinedNamesAndFallbackAuthor() throws Exception {
        var rs = row();
        when(rs.getObject("professorship_id")).thenReturn(9L); when(rs.getLong("professorship_id")).thenReturn(9L);
        when(rs.getString("professorship_name")).thenReturn("Cátedra");
        when(rs.getObject("topic_id")).thenReturn(5L); when(rs.getLong("topic_id")).thenReturn(5L);
        when(rs.getString("topic_name")).thenReturn("General");
        when(rs.getString("last_name")).thenReturn(null);
        var dto = ForumPostMapper.summary(rs, 0);
        assertEquals("Estudiante", dto.author().name());
        assertEquals(9L, dto.professorship().id()); assertEquals("Cátedra", dto.professorship().name());
        assertEquals(dto.subject(), dto.professorship().subject());
        assertEquals(5L, dto.topic().id()); assertEquals("General", dto.topic().name());
    }
}
