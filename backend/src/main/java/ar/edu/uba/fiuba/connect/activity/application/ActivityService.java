package ar.edu.uba.fiuba.connect.activity.application;

import ar.edu.uba.fiuba.connect.activity.api.ActivityItemDto;
import ar.edu.uba.fiuba.connect.activity.api.ActivityPageResponse;
import ar.edu.uba.fiuba.connect.reviews.ReviewsData;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Timestamp;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Service
public class ActivityService {

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private final JdbcTemplate jdbc;

    public ActivityService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public ActivityPageResponse<ActivityItemDto> getActivity(Long userId, int page, int size, String typeFilter) {
        if (page < 0) page = 0;
        if (size <= 0 || size > 100) size = 20;

        List<Object> params = new ArrayList<>();
        params.add(userId);

        String actionTypeCondition = buildActionTypeCondition(typeFilter, params);

        String countSql = "SELECT COUNT(*) FROM activity_log WHERE user_id = ?" + actionTypeCondition;
        Long total = jdbc.queryForObject(countSql, Long.class, params.toArray());

        String dataSql = """
                SELECT id, action_type, target_type, target_id, subject_code,
                       metadata, created_at
                FROM activity_log
                WHERE user_id = ?""" + actionTypeCondition + """
                 ORDER BY created_at DESC, id DESC
                LIMIT ? OFFSET ?
                """;

        List<Object> dataParams = new ArrayList<>(params);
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
                            Map<String, Object> parsed = MAPPER.readValue(metadataJson, Map.class);
                            if (parsed != null) {
                                metadataMap = new HashMap<>(parsed);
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

        items = deduplicateExactRepeats(items);
        items = enrichItems(items);

        int totalCount = total != null ? total.intValue() : 0;
        int totalPages = (int) Math.ceil((double) totalCount / size);
        return new ActivityPageResponse<>(items, page, size, totalCount, totalPages);
    }

    private List<ActivityItemDto> deduplicateExactRepeats(List<ActivityItemDto> items) {
        if (items.size() <= 1) return items;
        List<ActivityItemDto> result = new ArrayList<>(items.size());
        Map<String, OffsetDateTime> lastSeenAtByKey = new HashMap<>();
        for (ActivityItemDto item : items) {
            String title = item.metadata() != null && item.metadata().get("target_title") != null
                    ? String.valueOf(item.metadata().get("target_title"))
                    : "";
            String dedupKey = item.actionType() + "|" + item.targetType() + "|" + item.targetId() + "|" + title;
            OffsetDateTime prevTime = lastSeenAtByKey.get(dedupKey);
            if (prevTime != null && item.createdAt() != null
                    && Math.abs(java.time.Duration.between(item.createdAt(), prevTime).getSeconds()) <= 5) {
                continue;
            }
            if (item.createdAt() != null) {
                lastSeenAtByKey.put(dedupKey, item.createdAt());
            }
            result.add(item);
        }
        return result;
    }

    private List<ActivityItemDto> enrichItems(List<ActivityItemDto> items) {
        if (items.isEmpty()) return items;

        Set<Long> commentIds = new LinkedHashSet<>();
        Set<Long> postIds = new LinkedHashSet<>();
        Set<Long> exchangeRequestIds = new LinkedHashSet<>();
        Set<Long> reviewIds = new LinkedHashSet<>();
        Set<Long> targetUserIds = new LinkedHashSet<>();
        Set<String> subjectCodes = new LinkedHashSet<>();

        for (ActivityItemDto item : items) {
            if (item.subjectCode() != null && !item.subjectCode().isBlank()) {
                subjectCodes.add(item.subjectCode());
            }
            String action = item.actionType();
            if ("COMMENT_CREATED".equals(action) && "COMMENT".equals(item.targetType())) {
                commentIds.add(item.targetId());
                Object metaPostId = item.metadata().get("post_id");
                if (metaPostId instanceof Number n) {
                    postIds.add(n.longValue());
                }
            } else if ("POST".equals(item.targetType())) {
                postIds.add(item.targetId());
            } else if ("EXCHANGE_REQUEST_SENT".equals(action) || "EXCHANGE_REQUEST".equals(item.targetType())) {
                exchangeRequestIds.add(item.targetId());
            } else if ("REVIEW_PUBLISHED".equals(action) && "SECTION_REVIEW".equals(item.targetType())) {
                reviewIds.add(item.targetId());
            }
            Object targetUserIdObj = item.metadata().get("target_user_id");
            if (targetUserIdObj instanceof Number n) {
                targetUserIds.add(n.longValue());
            }
        }

        Map<Long, CommentDetails> commentDetailsById = fetchCommentDetails(commentIds);
        for (CommentDetails cd : commentDetailsById.values()) {
            if (cd.postId() != null) {
                postIds.add(cd.postId());
            }
        }

        Map<Long, PostDetails> postDetailsById = fetchPostDetails(postIds);
        for (PostDetails pd : postDetailsById.values()) {
            if (pd.subjectCode() != null && !pd.subjectCode().isBlank()) {
                subjectCodes.add(pd.subjectCode());
            }
        }

        Map<Long, List<Map<String, String>>> attachmentsByPostId = fetchPostAttachments(postIds);
        Map<Long, ExchangeDetails> exchangeById = fetchExchangeDetails(exchangeRequestIds);
        Map<Long, ReviewDetails> reviewById = fetchReviewDetails(reviewIds);
        Map<String, String> subjectNamesByCode = fetchSubjectNames(subjectCodes);
        Map<Long, String> userNamesById = fetchUserNames(targetUserIds);

        List<ActivityItemDto> enriched = new ArrayList<>(items.size());
        for (ActivityItemDto item : items) {
            Map<String, Object> meta = new HashMap<>(item.metadata());
            String subjectCode = item.subjectCode();

            if ("COMMENT_CREATED".equals(item.actionType())) {
                CommentDetails cd = commentDetailsById.get(item.targetId());
                Long postId = cd != null ? cd.postId()
                        : (meta.get("post_id") instanceof Number n ? n.longValue() : null);
                if (postId != null) {
                    meta.put("post_id", postId);
                }
                if (cd != null && cd.body() != null && !cd.body().isBlank()) {
                    meta.put("quote_preview", summarize(cd.body(), 220));
                    meta.put("full_body", cd.body().trim());
                }
                PostDetails pd = postId != null ? postDetailsById.get(postId) : null;
                if (pd != null) {
                    if (subjectCode == null || subjectCode.isBlank()) {
                        subjectCode = pd.subjectCode();
                    }
                    if (pd.subjectName() != null) {
                        meta.putIfAbsent("subject_name", pd.subjectName());
                    }
                    meta.put("post_title", pd.title());
                    String currentTitle = meta.get("target_title") != null ? String.valueOf(meta.get("target_title")) : "";
                    if (currentTitle.isBlank() || currentTitle.startsWith("Comentario en publicación")) {
                        meta.put("target_title", pd.title());
                    }
                }
            } else if ("POST".equals(item.targetType())) {
                Long postId = item.targetId();
                meta.putIfAbsent("post_id", postId);
                PostDetails pd = postDetailsById.get(postId);
                if (pd != null) {
                    if (subjectCode == null || subjectCode.isBlank()) {
                        subjectCode = pd.subjectCode();
                    }
                    if (pd.subjectName() != null) {
                        meta.putIfAbsent("subject_name", pd.subjectName());
                    }
                    meta.putIfAbsent("post_title", pd.title());
                    if (pd.body() != null && !pd.body().isBlank()) {
                        meta.put("quote_preview", summarize(pd.body(), 220));
                        meta.put("full_body", pd.body().trim());
                    }
                    if ("POST_CREATED".equals(item.actionType())) {
                        meta.put("target_title", pd.title());
                    }
                }
                List<Map<String, String>> files = attachmentsByPostId.get(postId);
                if (files != null && !files.isEmpty()) {
                    if ("POST_CREATED".equals(item.actionType())) {
                        meta.put("attachments", files);
                    } else if ("FILE_UPLOADED".equals(item.actionType())) {
                        String fileName = meta.get("target_title") != null ? String.valueOf(meta.get("target_title")) : "";
                        files.stream()
                                .filter(f -> fileName.equals(f.get("file_name")))
                                .findFirst()
                                .ifPresent(f -> meta.putIfAbsent("mime_type", f.get("mime_type")));
                    }
                }
            } else if ("EXCHANGE_REQUEST_SENT".equals(item.actionType())) {
                ExchangeDetails ed = exchangeById.get(item.targetId());
                if (ed != null) {
                    if ((subjectCode == null || subjectCode.isBlank()) && ed.subjectCode() != null) {
                        subjectCode = ed.subjectCode();
                    }
                    if (ed.subjectName() != null) {
                        meta.putIfAbsent("subject_name", ed.subjectName());
                    }
                    meta.putIfAbsent("from_course", ed.fromCourse());
                    meta.putIfAbsent("to_course", ed.toCourse());
                    meta.putIfAbsent("exchange_status", ed.status());
                }
            } else if ("REVIEW_PUBLISHED".equals(item.actionType())) {
                ReviewDetails rd = reviewById.get(item.targetId());
                if (rd != null) {
                    if ((subjectCode == null || subjectCode.isBlank()) && rd.subjectCode() != null) {
                        subjectCode = rd.subjectCode();
                    }
                    if (rd.subjectName() != null) {
                        meta.putIfAbsent("subject_name", rd.subjectName());
                    }
                    meta.putIfAbsent("subject_id", rd.subjectId());
                    meta.putIfAbsent("section_id", rd.sectionId());
                    meta.put("target_title", ReviewsData.sectionTitle(rd.courseCode(), rd.professors()));
                }
            }

            if (subjectCode != null && !meta.containsKey("subject_name")) {
                String subjectName = subjectNamesByCode.get(subjectCode);
                if (subjectName != null) {
                    meta.put("subject_name", subjectName);
                }
            }

            if (!meta.containsKey("target_user_name") && meta.get("target_user_id") instanceof Number n) {
                String userName = userNamesById.get(n.longValue());
                if (userName != null) {
                    meta.put("target_user_name", userName);
                }
            }

            enriched.add(new ActivityItemDto(
                    item.id(),
                    item.actionType(),
                    item.targetType(),
                    item.targetId(),
                    subjectCode,
                    meta,
                    item.createdAt()
            ));
        }
        return enriched;
    }

    private Map<Long, CommentDetails> fetchCommentDetails(Set<Long> commentIds) {
        if (commentIds.isEmpty()) return Map.of();
        String placeholders = placeholders(commentIds.size());
        Map<Long, CommentDetails> out = new HashMap<>();
        jdbc.query(
                "SELECT id, root_id AS post_id, body FROM posts WHERE id IN (" + placeholders + ")",
                rs -> {
                    long id = rs.getLong("id");
                    long postId = rs.getLong("post_id");
                    out.put(id, new CommentDetails(rs.wasNull() ? null : postId, rs.getString("body")));
                },
                commentIds.toArray()
        );
        return out;
    }

    private Map<Long, PostDetails> fetchPostDetails(Set<Long> postIds) {
        if (postIds.isEmpty()) return Map.of();
        String placeholders = placeholders(postIds.size());
        Map<Long, PostDetails> out = new HashMap<>();
        jdbc.query(
                """
                SELECT p.id, p.subject_code, fs.name AS subject_name, p.title, p.body
                FROM posts p
                LEFT JOIN forum_subjects fs ON fs.code = p.subject_code
                WHERE p.id IN (""" + placeholders + ")",
                (org.springframework.jdbc.core.RowCallbackHandler) rs -> out.put(
                        rs.getLong("id"),
                        new PostDetails(
                                rs.getString("subject_code"),
                                rs.getString("subject_name"),
                                rs.getString("title"),
                                rs.getString("body")
                        )
                ),
                postIds.toArray()
        );
        return out;
    }

    private Map<Long, List<Map<String, String>>> fetchPostAttachments(Set<Long> postIds) {
        if (postIds.isEmpty()) return Map.of();
        String placeholders = placeholders(postIds.size());
        Map<Long, List<Map<String, String>>> out = new HashMap<>();
        jdbc.query(
                "SELECT post_id, file_name, mime_type FROM post_files WHERE post_id IN (" + placeholders + ") ORDER BY id ASC",
                rs -> {
                    long postId = rs.getLong("post_id");
                    Map<String, String> file = new LinkedHashMap<>();
                    file.put("file_name", rs.getString("file_name"));
                    file.put("mime_type", rs.getString("mime_type"));
                    out.computeIfAbsent(postId, k -> new ArrayList<>()).add(file);
                },
                postIds.toArray()
        );
        return out;
    }

    private Map<Long, ExchangeDetails> fetchExchangeDetails(Set<Long> exchangeRequestIds) {
        if (exchangeRequestIds.isEmpty()) return Map.of();
        String placeholders = placeholders(exchangeRequestIds.size());
        Map<Long, ExchangeDetails> out = new HashMap<>();
        jdbc.query(
                """
                SELECT er.id, s.code AS subject_code, s.name AS subject_name,
                       sf.course_code AS from_course, st.course_code AS to_course, er.status
                FROM exchange_requests er
                JOIN academic_subjects s ON s.id = er.subject_id
                JOIN course_sections sf ON sf.id = er.from_section_id
                JOIN course_sections st ON st.id = er.to_section_id
                WHERE er.id IN (""" + placeholders + ")",
                (org.springframework.jdbc.core.RowCallbackHandler) rs -> out.put(
                        rs.getLong("id"),
                        new ExchangeDetails(
                                rs.getString("subject_code"),
                                rs.getString("subject_name"),
                                rs.getString("from_course"),
                                rs.getString("to_course"),
                                rs.getString("status")
                        )
                ),
                exchangeRequestIds.toArray()
        );
        return out;
    }

    private Map<Long, ReviewDetails> fetchReviewDetails(Set<Long> reviewIds) {
        if (reviewIds.isEmpty()) return Map.of();
        String placeholders = placeholders(reviewIds.size());
        Map<Long, ReviewDetails> out = new HashMap<>();
        jdbc.query(
                """
                SELECT sr.id, cs.subject_id, cs.id AS section_id, cs.course_code,
                       s.code AS subject_code, s.name AS subject_name,
                       ARRAY(SELECT sp.professor FROM section_professors sp WHERE sp.section_id = cs.id ORDER BY sp.professor) AS professors
                FROM section_reviews sr
                JOIN course_sections cs ON cs.id = sr.section_id
                JOIN academic_subjects s ON s.id = cs.subject_id
                WHERE sr.id IN (""" + placeholders + ")",
                (org.springframework.jdbc.core.RowCallbackHandler) rs -> {
                    java.sql.Array profArray = rs.getArray("professors");
                    List<String> professors = profArray == null
                            ? List.of()
                            : java.util.Arrays.asList((String[]) profArray.getArray());
                    out.put(
                            rs.getLong("id"),
                            new ReviewDetails(
                                    rs.getLong("subject_id"),
                                    rs.getLong("section_id"),
                                    rs.getString("course_code"),
                                    rs.getString("subject_code"),
                                    rs.getString("subject_name"),
                                    professors
                            )
                    );
                },
                reviewIds.toArray()
        );
        return out;
    }

    private Map<String, String> fetchSubjectNames(Set<String> subjectCodes) {
        if (subjectCodes.isEmpty()) return Map.of();
        String placeholders = placeholders(subjectCodes.size());
        Map<String, String> out = new HashMap<>();
        jdbc.query(
                "SELECT code, name FROM forum_subjects WHERE code IN (" + placeholders + ")",
                (org.springframework.jdbc.core.RowCallbackHandler) rs -> out.put(rs.getString("code"), rs.getString("name")),
                subjectCodes.toArray()
        );
        return out;
    }

    private Map<Long, String> fetchUserNames(Set<Long> userIds) {
        if (userIds.isEmpty()) return Map.of();
        String placeholders = placeholders(userIds.size());
        Map<Long, String> out = new HashMap<>();
        jdbc.query(
                "SELECT user_id, first_name, last_name FROM personal_data WHERE user_id IN (" + placeholders + ")",
                rs -> {
                    String first = rs.getString("first_name");
                    String last = rs.getString("last_name");
                    String full = ((first != null && !first.isBlank()) ? first.trim() : "")
                            + " "
                            + ((last != null && !last.isBlank()) ? last.trim() : "");
                    if (!full.trim().isEmpty()) {
                        out.put(rs.getLong("user_id"), full.trim());
                    }
                },
                userIds.toArray()
        );
        return out;
    }

    private static String placeholders(int count) {
        return String.join(",", Collections.nCopies(count, "?"));
    }

    private static String summarize(String text, int maxLen) {
        if (text == null) return "";
        String clean = text.replace("\r\n", "\n").replace("\r", "\n").trim();
        if (clean.length() <= maxLen) return clean;
        return clean.substring(0, maxLen - 1).trim() + "…";
    }

    private record CommentDetails(Long postId, String body) {}
    private record PostDetails(String subjectCode, String subjectName, String title, String body) {}
    private record ExchangeDetails(String subjectCode, String subjectName, String fromCourse, String toCourse, String status) {}
    private record ReviewDetails(long subjectId, long sectionId, String courseCode, String subjectCode, String subjectName, List<String> professors) {}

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
            String targetTitle = metadata != null && metadata.get("target_title") != null
                    ? String.valueOf(metadata.get("target_title"))
                    : "";
            Integer recent = jdbc.queryForObject(
                    """
                    SELECT COUNT(*) FROM activity_log
                    WHERE user_id = ? AND action_type = ? AND target_type = ? AND target_id = ?
                      AND COALESCE(metadata->>'target_title', '') = ?
                      AND created_at > now() - interval '5 seconds'
                    """,
                    Integer.class, userId, actionType, targetType, targetId, targetTitle);
            if (recent != null && recent > 0) {
                return;
            }

            String metadataJson = MAPPER.writeValueAsString(metadata != null ? metadata : Map.of());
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
