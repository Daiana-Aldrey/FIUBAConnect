package ar.edu.uba.fiuba.connect.activity.application;

import ar.edu.uba.fiuba.connect.activity.api.ActivityItemDto;
import ar.edu.uba.fiuba.connect.activity.api.ActivityPageResponse;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Timestamp;
import java.time.OffsetDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Service
public class ActivityService {

    private final JdbcTemplate jdbc;

    public ActivityService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public ActivityPageResponse<ActivityItemDto> getActivity(Long userId, int page, int size, String typeFilter) {
        if (page < 0) page = 0;
        if (size <= 0 || size > 100) size = 20;

        List<Object> params = new java.util.ArrayList<>();
        params.add(userId);

        String actionTypeCondition = buildActionTypeCondition(typeFilter, params);

        String countSql = "SELECT COUNT(*) FROM activity_log WHERE user_id = ?" + actionTypeCondition;
        Long total = jdbc.queryForObject(countSql, Long.class, params.toArray());

        String dataSql = """
                SELECT id, action_type, target_type, target_id, subject_code,
                       metadata, created_at
                FROM activity_log
                WHERE user_id = ?""" + actionTypeCondition + """
                 ORDER BY created_at DESC
                LIMIT ? OFFSET ?
                """;

        List<Object> dataParams = new java.util.ArrayList<>(params);
        dataParams.add(size);
        dataParams.add(page * size);

        List<ActivityItemDto> items = jdbc.query(
                dataSql,
                (rs, rowNum) -> {
                    Map<String, Object> metadataMap = new HashMap<>();
                    String metadataJson = rs.getString("metadata");
                    if (metadataJson != null && !metadataJson.isBlank()) {
                        try {
                            @SuppressWarnings("unchecked")
                            Map<String, Object> parsed = new ObjectMapper().readValue(metadataJson, Map.class);
                            if (parsed != null) {
                                metadataMap = parsed;
                            }
                        } catch (Exception ignored) {
                            // Si no se puede parsear, dejamos metadata vacío
                        }
                    }
                    Timestamp ts = rs.getTimestamp("created_at");
                    OffsetDateTime createdAt = ts != null ? ts.toInstant().atOffset(java.time.ZoneOffset.UTC) : null;
                    return new ActivityItemDto(
                            rs.getLong("id"),
                            rs.getString("action_type"),
                            rs.getString("target_type"),
                            rs.getLong("target_id"),
                            rs.getString("subject_code"),
                            metadataMap,
                            createdAt
                    );
                },
                dataParams.toArray()
        );

        int totalPages = (int) Math.ceil((double) total / size);
        return new ActivityPageResponse<>(items, page, size, total.intValue(), totalPages);
    }

    private String buildActionTypeCondition(String typeFilter, List<Object> params) {
        if (typeFilter == null || typeFilter.isBlank() || "all".equals(typeFilter)) {
            return "";
        }
        switch (typeFilter) {
            case "posts":
                params.add("POST_CREATED");
                params.add("COMMENT_CREATED");
                params.add("POST_RATED");
                params.add("FILE_UPLOADED");
                params.add("REVIEW_PUBLISHED");
                params.add("EXCHANGE_REQUEST_SENT");
                return " AND action_type IN (?, ?, ?, ?, ?, ?)";
            case "matches":
                params.add("MATCH_FOUND");
                return " AND action_type = ?";
            case "requests":
                params.add("CONNECTION_REQUEST_SENT");
                return " AND action_type = ?";
            default:
                return "";
        }
    }

    @Transactional
    public void logActivity(
            Long userId,
            String actionType,
            String targetType,
            Long targetId,
            String subjectCode,
            Map<String, Object> metadata
    ) {
        try {
            String metadataJson = new ObjectMapper().writeValueAsString(metadata);
            jdbc.update(
                    """
                    INSERT INTO activity_log (user_id, action_type, target_type, target_id, subject_code, metadata, created_at)
                    VALUES (?, ?, ?, ?, ?, ?::jsonb, ?)
                    """,
                    userId, actionType, targetType, targetId, subjectCode,
                    metadataJson, OffsetDateTime.now()
            );

            // Mantener solo las últimas 100 actividades por usuario para no guardar tablas gigantescas
            jdbc.update(
                    """
                    DELETE FROM activity_log
                    WHERE user_id = ?
                      AND id NOT IN (
                        SELECT id FROM activity_log
                        WHERE user_id = ?
                        ORDER BY created_at DESC, id DESC
                        LIMIT 100
                      )
                    """,
                    userId, userId
            );
        } catch (Exception e) {
            // No dejamos que un fallo al registrar actividad rompa la operación principal
            // (crear post, comentar, votar, etc.)
        }
    }
}
