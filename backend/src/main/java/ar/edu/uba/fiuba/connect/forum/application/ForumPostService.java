package ar.edu.uba.fiuba.connect.forum.application;

import ar.edu.uba.fiuba.connect.activity.application.ActivityService;
import ar.edu.uba.fiuba.connect.forum.api.ForumController.AuthorDto;
import ar.edu.uba.fiuba.connect.forum.api.ForumController.CommentContextDto;
import ar.edu.uba.fiuba.connect.forum.api.ForumController.CommentDto;
import ar.edu.uba.fiuba.connect.forum.api.ForumController.FileDto;
import ar.edu.uba.fiuba.connect.forum.api.ForumController.LinkDto;
import ar.edu.uba.fiuba.connect.forum.api.ForumController.PageResponse;
import ar.edu.uba.fiuba.connect.forum.api.ForumController.PostDetailDto;
import ar.edu.uba.fiuba.connect.forum.api.ForumController.PostRef;
import ar.edu.uba.fiuba.connect.forum.api.ForumController.PostSummaryDto;
import ar.edu.uba.fiuba.connect.forum.api.ForumController.TagDto;
import ar.edu.uba.fiuba.connect.forum.api.ForumController.TagRefDto;
import ar.edu.uba.fiuba.connect.forum.api.ForumPostMapper;
import ar.edu.uba.fiuba.connect.forum.application.ForumInteractionService.Interaction;
import ar.edu.uba.fiuba.connect.forum.application.ForumSearchService.Sort;
import ar.edu.uba.fiuba.connect.forum.domain.Post;
import ar.edu.uba.fiuba.connect.forum.infrastructure.PostRepository;
import ar.edu.uba.fiuba.connect.notification.application.NotificationService;
import ar.edu.uba.fiuba.connect.notification.domain.NotificationType;
import ar.edu.uba.fiuba.connect.storage.ImageOptimizerService;
import ar.edu.uba.fiuba.connect.storage.StorageService;
import ar.edu.uba.fiuba.connect.user.domain.User;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.text.Normalizer;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static ar.edu.uba.fiuba.connect.forum.application.ForumPostQueries.DETAIL_COLUMNS;
import static ar.edu.uba.fiuba.connect.forum.application.ForumPostQueries.FROM_POSTS;
import static ar.edu.uba.fiuba.connect.forum.application.ForumPostQueries.SUMMARY_COLUMNS;

/**
 * Casos de uso de publicaciones del foro: listado con filtros, detalle, comentarios, adjuntos,
 * creación con tags arbitrarios y marca de desactualizado.
 */
@Service
public class ForumPostService {

    public static final int MAX_TAGS = 8;
    public static final int MAX_LINKS = 5;
    public static final int MAX_TAG_LENGTH = 60;

    /** Columnas y agregados de un comentario (post con type = 'COMMENT'). */
    private static final String COMMENT_COLUMNS = "p.id, p.parent_id, p.root_id, p.depth, p.body, p.created_at, p.accepted, "
            + "u.id AS author_id, pd.first_name, pd.last_name, pd.avatar_url, "
            + "(SELECT COUNT(*) FROM posts ch WHERE ch.parent_id = p.id) AS replies_count, "
            + "p.descendants_count, "
            + "COUNT(cr.id) FILTER (WHERE cr.vote_type = 'LIKE') AS likes_count, "
            + "COUNT(cr.id) FILTER (WHERE cr.vote_type = 'DISLIKE') AS dislikes_count, "
            + "COUNT(cr.id) FILTER (WHERE cr.vote_type = 'LIKE') - COUNT(cr.id) FILTER (WHERE cr.vote_type = 'DISLIKE') AS net_votes, "
            + "MAX(cr.vote_type) FILTER (WHERE cr.user_id = ?) AS vote_by_me";
    private static final String COMMENT_FROM = " FROM posts p JOIN users u ON u.id = p.author_id "
            + "LEFT JOIN personal_data pd ON pd.user_id = u.id "
            + "LEFT JOIN content_ratings cr ON cr.content_type = 'COMMENT' AND cr.content_id = p.id ";
    private static final String COMMENT_GROUP = " GROUP BY p.id, u.id, pd.first_name, pd.last_name, pd.avatar_url ";
    private static final String COMMENT_ORDER = " ORDER BY p.accepted DESC, net_votes DESC, likes_count DESC, p.created_at ASC, p.id ASC ";

    public record ListCriteria(String subjectCode, Long professorshipId, Long topicId, String type,
                               String tag, Sort sort, int page, int size) {}

    public record NewPost(String subjectCode, Long professorshipId, String title, String body,
                          List<String> tags, List<String> links) {}

    private final JdbcTemplate db;
    private final StorageService storageService;
    private final ImageOptimizerService imageOptimizerService;
    private final NotificationService notificationService;
    private final PostRepository postRepository;
    private final ActivityService activityService;
    private final ForumInteractionService interactions;

    public ForumPostService(JdbcTemplate db,
                            StorageService storageService,
                            ImageOptimizerService imageOptimizerService,
                            NotificationService notificationService,
                            PostRepository postRepository,
                            ActivityService activityService,
                            ForumInteractionService interactions) {
        this.db = db;
        this.storageService = storageService;
        this.imageOptimizerService = imageOptimizerService;
        this.notificationService = notificationService;
        this.postRepository = postRepository;
        this.activityService = activityService;
        this.interactions = interactions;
    }

    // ------------------------------------------------------------------ lectura

    @Transactional(readOnly = true)
    public PageResponse<PostSummaryDto> list(ListCriteria c, Long userId) {
        int size = c.size() <= 0 || c.size() > 50 ? 10 : c.size();
        int page = Math.max(c.page(), 0);
        requireExists("SELECT COUNT(*) FROM forum_subjects WHERE code = ?", "Materia no encontrada", c.subjectCode());
        if (c.professorshipId() != null) {
            requireExists("SELECT COUNT(*) FROM professorships WHERE id = ? AND subject_code = ?", "Cátedra no encontrada",
                    c.professorshipId(), c.subjectCode());
        }
        if (c.topicId() != null) {
            requireExists("SELECT COUNT(*) FROM topics WHERE id = ? AND subject_code = ?", "Tema no encontrado",
                    c.topicId(), c.subjectCode());
        }

        StringBuilder where = new StringBuilder(" WHERE p.subject_code = ? AND p.parent_id IS NULL");
        List<Object> params = new ArrayList<>(List.of(c.subjectCode()));
        if (c.professorshipId() != null) {
            where.append(" AND (p.professorship_id = ? OR (p.professorship_id IS NULL AND p.type = 'MATERIAL'"
                    + " AND EXISTS (SELECT 1 FROM professorships fg WHERE fg.id = ? AND LOWER(fg.name) LIKE 'foro general%')))");
            params.add(c.professorshipId());
            params.add(c.professorshipId());
        }
        if (c.topicId() != null) {
            where.append(" AND p.topic_id = ?");
            params.add(c.topicId());
        }
        if (c.type() != null && !c.type().isBlank()) {
            if (!c.type().equals("QUESTION") && !c.type().equals("MATERIAL")) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "type inválido");
            }
            // Las publicaciones unificadas (sin type) se comportan como consultas.
            where.append(" AND COALESCE(p.type, 'QUESTION') = ?");
            params.add(c.type());
        }
        if (c.tag() != null && !c.tag().isBlank()) {
            where.append(" AND EXISTS (SELECT 1 FROM post_tags pt JOIN tags tg ON tg.id = pt.tag_id WHERE pt.post_id = p.id AND tg.slug = ?)");
            params.add(normalizeTag(c.tag()));
        }

        Integer total = db.queryForObject("SELECT COUNT(*) " + ForumPostQueries.FROM_POSTS_COUNT + where, Integer.class, params.toArray());
        int totalElements = total == null ? 0 : total;

        String profPriority = c.professorshipId() != null ? "CASE WHEN p.professorship_id IS NOT NULL THEN 0 ELSE 1 END, " : "";
        String orderBy = switch (c.sort() == null ? Sort.NEWEST : c.sort()) {
            case NEWEST -> profPriority + "p.created_at DESC, p.id DESC";
            case RELEVANCE, RATING -> profPriority + "r.likes_count - r.dislikes_count DESC, p.created_at DESC, p.id DESC";
        };
        List<Object> dataParams = new ArrayList<>();
        dataParams.add(userId);
        dataParams.addAll(params);
        dataParams.add(size);
        dataParams.add(page * size);
        List<PostSummaryDto> items = db.query(
                "SELECT " + SUMMARY_COLUMNS + " " + FROM_POSTS + where + " ORDER BY " + orderBy + " LIMIT ? OFFSET ?",
                ForumPostMapper::summary, dataParams.toArray());
        int totalPages = (int) Math.ceil((double) totalElements / size);
        return new PageResponse<>(withTags(items), page, size, totalElements, totalPages);
    }

    /** Consultas sin respuesta de compañeros en materias o cátedras seguidas por el estudiante. */
    @Transactional(readOnly = true)
    public PageResponse<PostSummaryDto> unansweredFollowed(Long userId, int page, int size) {
        int pageSize = size <= 0 || size > 20 ? 4 : size;
        int pageNumber = Math.max(page, 0);
        String where = "WHERE p.parent_id IS NULL AND COALESCE(p.type, 'QUESTION') <> 'MATERIAL' "
                + "AND NOT EXISTS (SELECT 1 FROM posts c WHERE c.root_id = p.id) "
                + "AND p.author_id <> ? "
                + "AND ( "
                + "    p.subject_code IN (SELECT subject_code FROM followed_subjects WHERE user_id = ?) "
                + "    OR p.professorship_id IN (SELECT professorship_id FROM followed_professorships WHERE user_id = ?) "
                + ") "
                + "AND NOT EXISTS ( "
                + "    SELECT 1 FROM user_blocks ub "
                + "    WHERE (ub.blocker_id = ? AND ub.blocked_id = p.author_id) "
                + "       OR (ub.blocker_id = p.author_id AND ub.blocked_id = ?) "
                + ") ";
        Integer total = db.queryForObject(
                "SELECT COUNT(*) " + ForumPostQueries.FROM_POSTS_COUNT + where,
                Integer.class, userId, userId, userId, userId, userId);
        int totalElements = total == null ? 0 : total;
        List<PostSummaryDto> items = totalElements == 0 ? List.of() : withTags(db.query(
                "SELECT " + SUMMARY_COLUMNS + " " + FROM_POSTS + where
                        + "ORDER BY p.created_at DESC, p.id DESC LIMIT ? OFFSET ?",
                ForumPostMapper::summary,
                userId, userId, userId, userId, userId, userId, pageSize, pageNumber * pageSize));
        int totalPages = (int) Math.ceil((double) totalElements / pageSize);
        return new PageResponse<>(items, pageNumber, pageSize, totalElements, totalPages);
    }

    /** Detalle de una publicación o de un comentario. Registra la visita en el grafo de recomendación. */
    @Transactional
    public PostDetailDto detail(Long postId, Long userId) {
        PostDetailDto dto = loadDetail(postId, userId);
        if (!dto.can_mark_outdated()) {
            Long rootId = dto.root_id() != null ? dto.root_id() : dto.id();
            interactions.record(userId, rootId, Interaction.VIEWED);
        }
        return dto;
    }

    private PostDetailDto loadDetail(Long postId, Long userId) {
        List<PostDetailDto> rows = db.query("SELECT " + DETAIL_COLUMNS + " " + FROM_POSTS + " WHERE p.id = ?", (rs, n) -> {
            PostSummaryDto s = ForumPostMapper.summary(rs, n);
            boolean isComment = "COMMENT".equals(s.type());
            Long parentId = rs.getObject("parent_id") != null ? rs.getLong("parent_id") : null;
            Long rootId = rs.getObject("root_id") != null ? rs.getLong("root_id") : null;
            int depth = rs.getInt("depth");
            boolean accepted = rs.getBoolean("accepted");
            Long rootAuthorId = rs.getObject("root_author_id") != null
                    ? rs.getLong("root_author_id") : s.author().id();
            boolean canAccept = isComment && depth == 1 && rootAuthorId.equals(userId);
            return new PostDetailDto(s.id(), s.type(), s.title(), rs.getString("body"), s.excerpt(), s.author(), s.created_at(),
                    s.subject(), s.professorship(), s.topic(), s.material_kind(), s.comments_count(),
                    s.likes_count(), s.dislikes_count(), s.vote_by_me(),
                    List.of(), List.of(), s.outdated(), !isComment && s.author().id().equals(userId), List.of(),
                    parentId, rootId, depth, accepted, canAccept, isComment && s.author().id().equals(userId), null, null);
        }, userId, postId);
        if (rows.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Publicación no encontrada");
        }
        PostDetailDto base = rows.get(0);
        boolean isComment = "COMMENT".equals(base.type());
        List<LinkDto> links = isComment ? List.of() : db.query("SELECT id, url FROM post_links WHERE post_id = ? ORDER BY id",
                (rs, n) -> new LinkDto(rs.getLong("id"), rs.getString("url")), postId);
        List<FileDto> files = isComment ? List.of() : db.query("SELECT id, file_name, file_path, mime_type, size_bytes FROM post_files WHERE post_id = ? ORDER BY id",
                (rs, n) -> new FileDto(rs.getLong("id"), rs.getString("file_name"), rs.getString("file_path"),
                        rs.getString("mime_type"), rs.getLong("size_bytes")), postId);
        List<TagRefDto> tags = isComment ? List.of() : tagsFor(List.of(postId)).getOrDefault(postId, List.of());

        PostRef contextPost = null;
        CommentContextDto contextParent = null;
        if (base.root_id() != null) {
            List<Map<String, Object>> rootRows = db.queryForList("SELECT id, title FROM posts WHERE id = ?", base.root_id());
            if (!rootRows.isEmpty()) {
                contextPost = new PostRef(((Number) rootRows.get(0).get("id")).longValue(), (String) rootRows.get(0).get("title"));
            }
            if (base.parent_id() != null && !base.parent_id().equals(base.root_id())) {
                contextParent = db.query(
                        "SELECT p.id, p.body, p.created_at, u.id AS author_id, pd.first_name, pd.last_name, pd.avatar_url "
                                + "FROM posts p JOIN users u ON u.id = p.author_id LEFT JOIN personal_data pd ON pd.user_id = u.id "
                                + "WHERE p.id = ?",
                        (rs, n) -> new CommentContextDto(rs.getLong("id"),
                                new AuthorDto(rs.getLong("author_id"), ForumPostMapper.authorName(rs.getString("first_name"), rs.getString("last_name")), rs.getString("avatar_url")),
                                rs.getString("body"), rs.getTimestamp("created_at").toInstant().atOffset(ZoneOffset.UTC)),
                        base.parent_id()).stream().findFirst().orElse(null);
            }
        }

        return new PostDetailDto(base.id(), base.type(), base.title(), base.body(), base.excerpt(), base.author(), base.created_at(),
                base.subject(), base.professorship(), base.topic(), base.material_kind(), base.comments_count(), base.likes_count(),
                base.dislikes_count(), base.vote_by_me(), links, files, base.outdated(), base.can_mark_outdated(), tags,
                base.parent_id(), base.root_id(), base.depth(), base.accepted(), base.can_accept(), base.can_delete(),
                contextPost, contextParent);
    }

    /**
     * Página de comentarios/respuestas directas de un post o comentario.
     * Ordena por relevancia (aceptada primero, luego votos netos) y adjunta las 2 respuestas
     * más relevantes de cada comentario como preview.
     */
    @Transactional(readOnly = true)
    public PageResponse<CommentDto> comments(Long parentId, Long userId, int page, int size) {
        Long rootAuthorId = rootAuthorIdFrom(requirePostRow(parentId));
        int pageSize = size <= 0 || size > 50 ? 10 : size;
        int pageNumber = Math.max(page, 0);
        Integer total = db.queryForObject("SELECT COUNT(*) FROM posts WHERE parent_id = ?", Integer.class, parentId);
        int totalElements = total == null ? 0 : total;
        List<CommentDto> items = totalElements == 0 ? List.of() : db.query(
                "SELECT " + COMMENT_COLUMNS + COMMENT_FROM + " WHERE p.parent_id = ? " + COMMENT_GROUP + COMMENT_ORDER + " LIMIT ? OFFSET ?",
                commentMapper(userId, rootAuthorId), userId, parentId, pageSize, pageNumber * pageSize);
        attachPreviews(items, userId, rootAuthorId);
        int totalPages = (int) Math.ceil((double) totalElements / pageSize);
        return new PageResponse<>(items, pageNumber, pageSize, totalElements, totalPages);
    }

    /**
     * Descendientes de un comentario en orden de creación y jerarquía (depth-first cronológico),
     * paginados de a 10. Se usa al expandir una conversación con "Ver más respuestas".
     */
    @Transactional(readOnly = true)
    public PageResponse<CommentDto> commentReplies(Long commentId, Long userId, int page, int size) {
        Long rootAuthorId = rootAuthorIdFrom(requirePostRow(commentId));
        int pageSize = size <= 0 || size > 50 ? 10 : size;
        int pageNumber = Math.max(page, 0);
        String sql = "WITH RECURSIVE sub AS ("
                + "SELECT p.id, to_char(p.created_at AT TIME ZONE 'UTC', 'YYYYMMDDHH24MISSUS') || '-' || lpad(p.id::text, 19, '0') AS path "
                + "FROM posts p WHERE p.parent_id = ? "
                + "UNION ALL "
                + "SELECT c.id, s.path || '/' || to_char(c.created_at AT TIME ZONE 'UTC', 'YYYYMMDDHH24MISSUS') || '-' || lpad(c.id::text, 19, '0') "
                + "FROM posts c JOIN sub s ON c.parent_id = s.id) "
                + "SELECT " + COMMENT_COLUMNS + ", COUNT(*) OVER() AS total_elements " + COMMENT_FROM
                + " JOIN sub s ON s.id = p.id "
                + " GROUP BY p.id, u.id, pd.first_name, pd.last_name, pd.avatar_url, s.path "
                + " ORDER BY s.path LIMIT ? OFFSET ?";
        List<CommentDto> items = new ArrayList<>();
        int[] totalHolder = {0};
        RowMapper<CommentDto> mapper = commentMapper(userId, rootAuthorId);
        db.query(sql, rs -> {
            totalHolder[0] = rs.getInt("total_elements");
            items.add(mapper.mapRow(rs, items.size()));
        }, commentId, userId, pageSize, pageNumber * pageSize);
        int totalElements = totalHolder[0];
        // Con un offset más allá del final no hay filas de donde leer el window count.
        if (items.isEmpty() && pageNumber > 0) {
            Integer counted = db.queryForObject(
                    "WITH RECURSIVE sub AS (SELECT id FROM posts WHERE parent_id = ? "
                            + "UNION ALL SELECT c.id FROM posts c JOIN sub s ON c.parent_id = s.id) SELECT COUNT(*) FROM sub",
                    Integer.class, commentId);
            totalElements = counted == null ? 0 : counted;
        }
        int totalPages = (int) Math.ceil((double) totalElements / pageSize);
        return new PageResponse<>(items, pageNumber, pageSize, totalElements, totalPages);
    }

    /** Tags de cada publicación, en una sola consulta (evita N+1 en los listados). */
    public Map<Long, List<TagRefDto>> tagsFor(Collection<Long> postIds) {
        if (postIds.isEmpty()) return Map.of();
        String placeholders = String.join(",", Collections.nCopies(postIds.size(), "?"));
        Map<Long, List<TagRefDto>> result = new HashMap<>();
        db.query("SELECT pt.post_id, tg.slug, tg.display_name FROM post_tags pt JOIN tags tg ON tg.id = pt.tag_id "
                        + "WHERE pt.post_id IN (" + placeholders + ") ORDER BY pt.created_at, tg.display_name",
                rs -> {
                    result.computeIfAbsent(rs.getLong("post_id"), k -> new ArrayList<>())
                            .add(new TagRefDto(rs.getString("slug"), rs.getString("display_name")));
                }, postIds.toArray());
        return result;
    }

    public List<PostSummaryDto> withTags(List<PostSummaryDto> items) {
        Map<Long, List<TagRefDto>> tags = tagsFor(items.stream().map(PostSummaryDto::id).toList());
        return items.stream().map(p -> p.withTags(tags.getOrDefault(p.id(), List.of()))).toList();
    }

    /** Cantidad de publicaciones por cátedra, en una sola consulta agrupada.
     *  Los materiales sin cátedra asignada se contabilizan en el Foro General de la materia. */
    @Transactional(readOnly = true)
    public Map<Long, Integer> postCountsByProfessorship() {
        Map<Long, Integer> counts = new HashMap<>();
        db.query("""
                SELECT pr.id AS professorship_id, COUNT(p.id) AS n
                FROM professorships pr
                JOIN posts p ON p.subject_code = pr.subject_code
                    AND p.parent_id IS NULL
                    AND (
                        p.professorship_id = pr.id
                        OR (p.professorship_id IS NULL AND p.type = 'MATERIAL' AND LOWER(pr.name) LIKE 'foro general%')
                    )
                GROUP BY pr.id
                """,
                rs -> { counts.put(rs.getLong("professorship_id"), rs.getInt("n")); });
        return counts;
    }

    /** Materias de foro que el usuario está cursando (según su situación académica). */
    @Transactional(readOnly = true)
    public Set<String> forumSubjectsInProgress(Long userId) {
        return new java.util.HashSet<>(db.queryForList(
                "SELECT DISTINCT fsc.forum_subject_code FROM academic_subject_courses asc_ "
                        + "JOIN forum_subject_codes fsc ON fsc.code = asc_.subject_code "
                        + "WHERE asc_.user_id = ? AND asc_.state = 'IN_PROGRESS'", String.class, userId));
    }

    /** Autocompletado y tags populares (globales o de una materia). */
    @Transactional(readOnly = true)
    public List<TagDto> tags(String query, String subjectCode, int limit) {
        int max = limit <= 0 || limit > 50 ? 20 : limit;
        StringBuilder sql = new StringBuilder("SELECT tg.id, tg.slug, tg.display_name, ");
        List<Object> params = new ArrayList<>();
        if (subjectCode != null && !subjectCode.isBlank()) {
            sql.append("COUNT(*)::int AS usage_count FROM tags tg JOIN post_tags pt ON pt.tag_id = tg.id "
                    + "JOIN posts p ON p.id = pt.post_id WHERE p.parent_id IS NULL AND p.subject_code = ?");
            params.add(subjectCode);
        } else {
            sql.append("tg.usage_count FROM tags tg WHERE 1 = 1");
        }
        String slugPrefix = normalizeTag(query);
        if (!slugPrefix.isBlank()) {
            sql.append(" AND tg.slug LIKE ?");
            params.add(slugPrefix.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%");
        }
        if (subjectCode != null && !subjectCode.isBlank()) {
            sql.append(" GROUP BY tg.id");
        }
        sql.append(" ORDER BY usage_count DESC, tg.display_name LIMIT ?");
        params.add(max);
        return db.query(sql.toString(), (rs, n) -> new TagDto(rs.getLong("id"), rs.getString("slug"),
                rs.getString("display_name"), rs.getInt("usage_count")), params.toArray());
    }

    // ------------------------------------------------------------------ escritura

    @Transactional
    public Long create(User author, NewPost req) {
        requireExists("SELECT COUNT(*) FROM forum_subjects WHERE code = ?", "Materia no encontrada", req.subjectCode());
        if (req.professorshipId() != null) {
            List<String> subjects = db.queryForList("SELECT subject_code FROM professorships WHERE id = ?", String.class, req.professorshipId());
            if (subjects.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Cátedra no encontrada");
            if (!subjects.get(0).equals(req.subjectCode())) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "La cátedra no pertenece a la materia");
            }
        }
        String title = req.title().trim();
        Long postId = db.queryForObject(
                "INSERT INTO posts (author_id, subject_code, professorship_id, title, body, created_at) VALUES (?, ?, ?, ?, ?, now()) RETURNING id",
                Long.class, author.getId(), req.subjectCode(), req.professorshipId(), title, req.body().trim());

        for (Map.Entry<String, String> tag : distinctTags(req.tags()).entrySet()) {
            Long tagId = db.queryForObject("INSERT INTO tags (slug, display_name, usage_count) VALUES (?, ?, 1) "
                    + "ON CONFLICT (slug) DO UPDATE SET usage_count = tags.usage_count + 1 RETURNING id",
                    Long.class, tag.getKey(), tag.getValue());
            db.update("INSERT INTO post_tags (post_id, tag_id) VALUES (?, ?) ON CONFLICT DO NOTHING", postId, tagId);
        }
        for (String link : req.links() == null ? List.<String>of() : req.links()) {
            if (link != null && !link.isBlank()) {
                db.update("INSERT INTO post_links (post_id, url, created_at) VALUES (?, ?, now())", postId, link.trim());
            }
        }

        postRepository.findById(postId).ifPresent(notificationService::notifyFollowersOfPost);
        activityService.logActivity(author.getId(), "POST_CREATED", "POST", postId, req.subjectCode(), Map.of("target_title", title));
        interactions.record(author.getId(), postId, Interaction.AUTHORED);
        return postId;
    }

    @Transactional
    public void setOutdated(Long postId, User user, boolean outdated) {
        requireAuthor(postId, user, "Solo el autor puede cambiar esta marca");
        db.update("UPDATE posts SET outdated = ? WHERE id = ?", outdated, postId);
    }

    /**
     * Crea una respuesta. {@code parentId} puede ser una publicación raíz o un comentario,
     * lo que permite profundidad ilimitada.
     */
    @Transactional
    public CommentDto addComment(Long parentId, User user, String body) {
        Map<String, Object> parent = requirePostRow(parentId);
        Long rootId = parent.get("root_id") != null ? ((Number) parent.get("root_id")).longValue() : parentId;
        int depth = ((Number) parent.get("depth")).intValue() + 1;
        Long rootAuthorId = rootAuthorIdFrom(parent);
        String subjectCode = (String) parent.get("subject_code");
        String rootTitle = (String) parent.get("root_title");

        Map<String, Object> row = db.queryForMap(
                "INSERT INTO posts (author_id, type, subject_code, professorship_id, topic_id, title, body, created_at, parent_id, root_id, depth) "
                        + "VALUES (?, 'COMMENT', ?, ?, ?, NULL, ?, now(), ?, ?, ?) RETURNING id, created_at",
                user.getId(), subjectCode, parent.get("professorship_id"), parent.get("topic_id"), body, parentId, rootId, depth);
        Long commentId = ((Number) row.get("id")).longValue();
        var createdAt = ((java.sql.Timestamp) row.get("created_at")).toInstant().atOffset(ZoneOffset.UTC);
        incrementAncestors(parentId, 1);

        Map<String, Object> authorRow = db.queryForMap(
                "SELECT pd.first_name, pd.last_name, pd.avatar_url FROM users u LEFT JOIN personal_data pd ON pd.user_id = u.id WHERE u.id = ?",
                user.getId());
        String authorName = ForumPostMapper.authorName((String) authorRow.get("first_name"), (String) authorRow.get("last_name"));

        // Solo cargamos al destinatario; las FK de la notificación se resuelven con referencias
        // perezosas, así que evitamos dos consultas extra por cada respuesta creada.
        Post parentPost = postRepository.findById(parentId).orElse(null);
        if (parentPost != null) {
            Post rootPost = rootId.equals(parentId) ? parentPost : postRepository.getReferenceById(rootId);
            Post commentPost = postRepository.getReferenceById(commentId);
            boolean direct = parentId.equals(rootId);
            String title = direct ? "Nuevo comentario en tu publicación" : "Nueva respuesta a tu comentario";
            String message = direct
                    ? authorName + " comentó en \"" + rootTitle + "\""
                    : authorName + " respondió a tu comentario en \"" + rootTitle + "\"";
            notificationService.notifyUser(parentPost.getAuthor(), NotificationType.CONTENT_COMMENTED, title, message,
                    "/foros/p/" + commentId, user, "comment_" + commentId, rootPost, commentPost);
        }

        String preview = body.replace("\r\n", "\n").replace("\r", "\n").trim();
        if (preview.length() > 220) {
            preview = preview.substring(0, 219).trim() + "…";
        }
        Map<String, Object> metadata = new HashMap<>();
        metadata.put("target_title", rootTitle);
        metadata.put("post_id", rootId);
        metadata.put("post_title", rootTitle);
        metadata.put("quote_preview", preview);
        metadata.put("parent_id", parentId);
        activityService.logActivity(user.getId(), "COMMENT_CREATED", "COMMENT", commentId, subjectCode, metadata);
        interactions.record(user.getId(), rootId, Interaction.COMMENTED);

        boolean canAccept = user.getId().equals(rootAuthorId) && depth == 1;
        return new CommentDto(commentId, parentId, rootId, depth,
                new AuthorDto(user.getId(), authorName, (String) authorRow.get("avatar_url")),
                body, createdAt, true, false, canAccept, 0, 0, null, 0, 0, List.of());
    }

    /** Edita un comentario propio. Devuelve el cuerpo guardado (ya normalizado). */
    @Transactional
    public String updateComment(Long postId, Long commentId, User user, String body) {
        Map<String, Object> comment = requireOwnedComment(postId, commentId, user,
                "No autorizado para editar este comentario");
        db.update("UPDATE posts SET body = ? WHERE id = ?", body, commentId);
        return body;
    }

    /** Elimina un comentario y todo su subárbol, junto con sus votos y actividad. */
    @Transactional
    public void deleteComment(Long postId, Long commentId, User user) {
        requireOwnedComment(postId, commentId, user, "No autorizado para eliminar este comentario");
        List<Long> ids = db.queryForList(
                "WITH RECURSIVE sub AS (SELECT id FROM posts WHERE id = ? "
                        + "UNION ALL SELECT c.id FROM posts c JOIN sub s ON c.parent_id = s.id) SELECT id FROM sub",
                Long.class, commentId);
        if (!ids.isEmpty()) {
            decrementAncestors(commentId, ids.size());
            String placeholders = String.join(",", Collections.nCopies(ids.size(), "?"));
            db.update("DELETE FROM activity_log WHERE action_type = 'COMMENT_CREATED' AND target_type = 'COMMENT' "
                    + "AND target_id IN (" + placeholders + ")", ids.toArray());
            db.update("DELETE FROM content_ratings WHERE content_type = 'COMMENT' AND content_id IN (" + placeholders + ")",
                    ids.toArray());
        }
        db.update("DELETE FROM posts WHERE id = ?", commentId);
    }

    /**
     * Marca o desmarca una respuesta directa como aceptada. Solo puede hacerlo el autor
     * de la publicación raíz y hay una sola respuesta aceptada por publicación.
     */
    @Transactional
    public void setAccepted(Long rootId, Long commentId, User user, boolean accepted) {
        List<Long> rootAuthors = db.queryForList(
                "SELECT author_id FROM posts WHERE id = ? AND parent_id IS NULL", Long.class, rootId);
        if (rootAuthors.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Publicación no encontrada");
        }
        if (!rootAuthors.get(0).equals(user.getId())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "Solo el autor de la publicación puede marcar una respuesta como aceptada");
        }
        List<Map<String, Object>> rows = db.queryForList(
                "SELECT type, parent_id FROM posts WHERE id = ?", commentId);
        if (rows.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Comentario no encontrado");
        }
        Map<String, Object> comment = rows.get(0);
        boolean direct = "COMMENT".equals(comment.get("type")) && comment.get("parent_id") != null
                && ((Number) comment.get("parent_id")).longValue() == rootId;
        if (!direct) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Solo podés aceptar respuestas directas a tu publicación");
        }
        if (accepted) {
            db.update("UPDATE posts SET accepted = FALSE WHERE parent_id = ? AND accepted = TRUE", rootId);
            db.update("UPDATE posts SET accepted = TRUE WHERE id = ?", commentId);
        } else {
            db.update("UPDATE posts SET accepted = FALSE WHERE id = ?", commentId);
        }
    }

    @Transactional
    public FileDto attachFile(Long postId, User user, MultipartFile file) {
        Map<String, Object> postInfo = requirePostInfo(postId);
        Long postAuthorId = ((Number) postInfo.get("author_id")).longValue();
        if (!postAuthorId.equals(user.getId())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Solo el autor puede adjuntar archivos a esta publicación");
        }
        String postSubjectCode = (String) postInfo.get("subject_code");
        String postTitle = (String) postInfo.get("title");
        if (file == null || file.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "El archivo no puede estar vacío");
        }
        try {
            var processed = imageOptimizerService.processPostFile(file);
            String fileKey = "posts/" + postId + "/" + UUID.randomUUID() + "." + processed.extension();
            storageService.uploadFile(fileKey, processed.inputStream(), processed.sizeBytes(), processed.contentType());
            String fileName = safeFileName(file.getOriginalFilename());
            Long fileId = db.queryForObject("INSERT INTO post_files (post_id, file_name, file_path, mime_type, size_bytes) "
                    + "VALUES (?, ?, ?, ?, ?) RETURNING id", Long.class, postId, fileName, fileKey, processed.contentType(), processed.sizeBytes());
            activityService.logActivity(user.getId(), "FILE_UPLOADED", "POST", postId, postSubjectCode,
                    Map.of("target_title", fileName, "post_id", postId, "post_title", postTitle, "mime_type", processed.contentType()));
            return new FileDto(fileId, fileName, fileKey, processed.contentType(), processed.sizeBytes());
        } catch (IOException e) {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "Error al procesar el archivo adjunto", e);
        }
    }

    @Transactional
    public void deleteFile(Long postId, Long fileId, User user) {
        requireAuthor(postId, user, "Solo el autor puede eliminar archivos de esta publicación");
        List<String> paths = db.queryForList("SELECT file_path FROM post_files WHERE id = ? AND post_id = ?", String.class, fileId, postId);
        if (paths.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Archivo adjunto no encontrado");
        db.update("DELETE FROM post_files WHERE id = ? AND post_id = ?", fileId, postId);
        storageService.deleteFile(paths.get(0));
    }

    // ------------------------------------------------------------------ helpers

    /**
     * Normaliza un tag a slug: minúsculas, sin tildes (ñ → n, igual que la búsqueda), alfanumérico + guiones.
     * No cambiar sin migrar los slugs existentes: generaría tags duplicados.
     */
    public static String normalizeTag(String input) {
        if (input == null || input.isBlank()) return "";
        String s = input.trim().replaceFirst("^#+", "").toLowerCase(Locale.ROOT);
        s = Normalizer.normalize(s, Normalizer.Form.NFD).replaceAll("\\p{M}", "");
        s = s.replaceAll("[^a-z0-9]+", "-").replaceAll("^-+|-+$", "");
        return s.length() > MAX_TAG_LENGTH ? s.substring(0, MAX_TAG_LENGTH).replaceAll("-+$", "") : s;
    }

    /** slug → display name, sin duplicados y respetando el orden ingresado. */
    static Map<String, String> distinctTags(List<String> tags) {
        Map<String, String> result = new java.util.LinkedHashMap<>();
        if (tags == null) return result;
        for (String raw : tags) {
            String slug = normalizeTag(raw);
            if (slug.isBlank() || result.containsKey(slug)) continue;
            String display = raw.trim().replaceFirst("^#+", "").trim();
            result.put(slug, display.length() > MAX_TAG_LENGTH ? display.substring(0, MAX_TAG_LENGTH) : display);
        }
        return result;
    }

    static Set<String> slugs(List<String> tags) {
        return new LinkedHashSet<>(distinctTags(tags).keySet());
    }

    private static String safeFileName(String original) {
        String name = original == null || original.isBlank() ? "archivo" : original;
        name = name.replaceAll("[\\\\/\\r\\n\\u0000]+", "_");
        return name.length() > 255 ? name.substring(name.length() - 255) : name;
    }

    /** Actualiza el contador desnormalizado de todos los ancestros al agregar una respuesta. */
    private void incrementAncestors(Long parentId, int delta) {
        db.update("""
                WITH RECURSIVE ancestors AS (
                    SELECT id, parent_id FROM posts WHERE id = ?
                    UNION ALL
                    SELECT p.id, p.parent_id FROM posts p JOIN ancestors a ON p.id = a.parent_id
                )
                UPDATE posts SET descendants_count = descendants_count + ?
                WHERE id IN (SELECT id FROM ancestors)
                """, parentId, delta);
    }

    /** Descuenta el subárbol borrado de todos los ancestros (sin incluir los nodos eliminados). */
    private void decrementAncestors(Long commentId, int subtreeSize) {
        db.update("""
                WITH RECURSIVE ancestors AS (
                    SELECT parent_id AS id FROM posts WHERE id = ? AND parent_id IS NOT NULL
                    UNION ALL
                    SELECT p.parent_id FROM posts p JOIN ancestors a ON p.id = a.id
                    WHERE p.parent_id IS NOT NULL
                )
                UPDATE posts SET descendants_count = GREATEST(0, descendants_count - ?)
                WHERE id IN (SELECT id FROM ancestors)
                """, commentId, subtreeSize);
    }

    /** Fila completa de un post o comentario, o 404. */
    private Map<String, Object> requirePostRow(Long postId) {
        List<Map<String, Object>> rows = db.queryForList(
                "SELECT id, author_id, root_id, depth, type, subject_code, professorship_id, topic_id, title, "
                        + "(SELECT author_id FROM posts WHERE id = root_id) AS root_author_id, "
                        + "(SELECT title FROM posts WHERE id = root_id) AS root_title "
                        + "FROM posts WHERE id = ?", postId);
        if (rows.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Publicación no encontrada");
        return rows.get(0);
    }

    /** Autor de la publicación raíz del hilo, ya incluido en la fila devuelta por {@link #requirePostRow}. */
    private Long rootAuthorIdFrom(Map<String, Object> row) {
        return row.get("root_author_id") != null
                ? ((Number) row.get("root_author_id")).longValue()
                : ((Number) row.get("author_id")).longValue();
    }

    /** Valida que el comentario exista, pertenezca al hilo y sea del usuario. */
    private Map<String, Object> requireOwnedComment(Long postId, Long commentId, User user, String forbiddenMessage) {
        List<Map<String, Object>> rows = db.queryForList(
                "SELECT author_id, root_id, type FROM posts WHERE id = ?", commentId);
        if (rows.isEmpty() || !"COMMENT".equals(rows.get(0).get("type"))
                || rows.get(0).get("root_id") == null
                || ((Number) rows.get(0).get("root_id")).longValue() != postId) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Comentario no encontrado");
        }
        if (!((Number) rows.get(0).get("author_id")).equals(user.getId())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, forbiddenMessage);
        }
        return rows.get(0);
    }

    private RowMapper<CommentDto> commentMapper(Long userId, Long rootAuthorId) {
        return (rs, n) -> {
            long authorId = rs.getLong("author_id");
            long parentId = rs.getLong("parent_id");
            long rootId = rs.getLong("root_id");
            int depth = rs.getInt("depth");
            boolean canAccept = depth == 1 && parentId == rootId
                    && rootAuthorId != null && rootAuthorId.equals(userId);
            return new CommentDto(rs.getLong("id"), parentId, rootId, depth,
                    new AuthorDto(authorId, ForumPostMapper.authorName(rs.getString("first_name"), rs.getString("last_name")),
                            rs.getString("avatar_url")),
                    rs.getString("body"), rs.getTimestamp("created_at").toInstant().atOffset(ZoneOffset.UTC),
                    authorId == userId, rs.getBoolean("accepted"), canAccept,
                    rs.getInt("likes_count"), rs.getInt("dislikes_count"), rs.getString("vote_by_me"),
                    rs.getInt("replies_count"), rs.getInt("descendants_count"), List.of());
        };
    }

    /**
     * Adjunta las 2 respuestas más relevantes de cada conversación en una sola consulta.
     * Se busca en todo el subárbol (no solo en los hijos directos) para que una respuesta
     * anidada muy valorada aparezca en la página del post.
     */
    private void attachPreviews(List<CommentDto> items, Long userId, Long rootAuthorId) {
        if (items.isEmpty()) return;
        String placeholders = String.join(",", Collections.nCopies(items.size(), "?"));
        List<Object> params = new ArrayList<>();
        params.addAll(items.stream().map(CommentDto::id).toList());
        params.add(userId); // el ? de COMMENT_COLUMNS aparece después de la CTE
        String sql = "WITH RECURSIVE descendants AS ("
                + "SELECT c.id, c.parent_id AS thread_parent FROM posts c WHERE c.parent_id IN (" + placeholders + ") "
                + "UNION ALL "
                + "SELECT c.id, d.thread_parent FROM posts c JOIN descendants d ON c.parent_id = d.id"
                + ") "
                + "SELECT * FROM ("
                + "SELECT q.*, ROW_NUMBER() OVER (PARTITION BY q.thread_parent "
                + "ORDER BY q.accepted DESC, q.net_votes DESC, q.likes_count DESC, q.created_at ASC, q.id ASC) AS rn "
                + "FROM (SELECT d.thread_parent, " + COMMENT_COLUMNS + COMMENT_FROM
                + " JOIN descendants d ON d.id = p.id "
                + " GROUP BY p.id, u.id, pd.first_name, pd.last_name, pd.avatar_url, d.thread_parent) q) s "
                + "WHERE s.rn <= 2 ORDER BY s.thread_parent, s.rn";
        Map<Long, List<CommentDto>> previews = new HashMap<>();
        RowMapper<CommentDto> mapper = commentMapper(userId, rootAuthorId);
        db.query(sql, rs -> {
            long threadParent = rs.getLong("thread_parent");
            CommentDto dto = mapper.mapRow(rs, 0);
            previews.computeIfAbsent(threadParent, k -> new ArrayList<>()).add(dto);
        }, params.toArray());
        for (int i = 0; i < items.size(); i++) {
            CommentDto comment = items.get(i);
            items.set(i, comment.withPreviewReplies(previews.getOrDefault(comment.id(), List.of())));
        }
    }

    /** Devuelve datos básicos de la publicación o 404. */
    private Map<String, Object> requirePostInfo(Long postId) {
        List<Map<String, Object>> rows = db.queryForList("SELECT author_id, subject_code, title FROM posts WHERE id = ?", postId);
        if (rows.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Publicación no encontrada");
        return rows.get(0);
    }

    /** Devuelve el autor de la publicación o 404. */
    private Long requirePost(Long postId) {
        List<Long> authors = db.queryForList("SELECT author_id FROM posts WHERE id = ?", Long.class, postId);
        if (authors.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Publicación no encontrada");
        return authors.get(0);
    }

    private void requireAuthor(Long postId, User user, String forbiddenMessage) {
        if (!requirePost(postId).equals(user.getId())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, forbiddenMessage);
        }
    }

    private void requireExists(String countSql, String notFoundMessage, Object... params) {
        Integer n = db.queryForObject(countSql, Integer.class, params);
        if (n == null || n == 0) throw new ResponseStatusException(HttpStatus.NOT_FOUND, notFoundMessage);
    }
}
