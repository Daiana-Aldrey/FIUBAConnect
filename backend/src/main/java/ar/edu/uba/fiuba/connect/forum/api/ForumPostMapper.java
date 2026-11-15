package ar.edu.uba.fiuba.connect.forum.api;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import static ar.edu.uba.fiuba.connect.forum.api.ForumController.*;

/** Conversión compartida por el listado y las publicaciones relacionadas. */
public final class ForumPostMapper {
    private ForumPostMapper() {}

    public static String authorName(String first, String last) {
        return first != null && last != null && !first.isBlank() && !last.isBlank()
            ? first + " " + last : "Estudiante";
    }

    public static PostSummaryDto summary(ResultSet rs, int rowNum) throws SQLException {
            Long id = rs.getLong("id");
            String typeVal = rs.getString("type");
            String title = rs.getString("title");
            String excerpt = rs.getString("excerpt");
            OffsetDateTime createdAt = rs.getTimestamp("created_at").toInstant().atOffset(ZoneOffset.UTC);
            String subjCode = rs.getString("subject_code");
            String subjName = rs.getString("subject_name");
            Long profId = rs.getObject("professorship_id") != null ? rs.getLong("professorship_id") : null;
            String profName = rs.getString("professorship_name");
            Long topicId = rs.getObject("topic_id") != null ? rs.getLong("topic_id") : null;
            String topicName = rs.getString("topic_name");
            String materialKind = rs.getString("material_kind");
            Long authorId = rs.getLong("author_id");
            String first = rs.getString("first_name");
            String last = rs.getString("last_name");
            String avatar = rs.getString("avatar_url");
            String authorName = authorName(first, last);
            AuthorDto author = new AuthorDto(authorId, authorName, avatar);
            SubjectDto sub = new SubjectDto(subjCode, subjName);
            ProfessorshipDto profDto = profId != null ? new ProfessorshipDto(profId, profName, sub, List.of(), 0) : null;
            TopicDto topicDto = topicId != null ? new TopicDto(topicId, topicName) : null;
            int commentsCount = rs.getInt("comments_count");
            int likesCount = rs.getInt("likes_count");
            int dislikesCount = rs.getInt("dislikes_count");
            String voteByMe = rs.getString("vote_by_me");
            return new PostSummaryDto(id, typeVal, title, excerpt, author, createdAt, sub, profDto, topicDto, materialKind, commentsCount, likesCount, dislikesCount, voteByMe, rs.getBoolean("outdated"), List.of());
    }
}
