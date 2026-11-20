package ar.edu.uba.fiuba.connect.forum.application;

import ar.edu.uba.fiuba.connect.activity.application.ActivityService;
import ar.edu.uba.fiuba.connect.forum.api.ForumController.AuthorDto;
import ar.edu.uba.fiuba.connect.forum.api.ForumController.CommentDto;
import ar.edu.uba.fiuba.connect.forum.api.ForumController.FileDto;
import ar.edu.uba.fiuba.connect.forum.api.ForumController.LinkDto;
import ar.edu.uba.fiuba.connect.forum.api.ForumController.PageResponse;
import ar.edu.uba.fiuba.connect.forum.api.ForumController.PostDetailDto;
import ar.edu.uba.fiuba.connect.forum.api.ForumController.PostSummaryDto;
import ar.edu.uba.fiuba.connect.forum.api.ForumController.TagDto;
import ar.edu.uba.fiuba.connect.forum.api.ForumController.TagRefDto;
import ar.edu.uba.fiuba.connect.forum.api.ForumPostMapper;
import ar.edu.uba.fiuba.connect.forum.application.ForumInteractionService.Interaction;
import ar.edu.uba.fiuba.connect.forum.application.ForumSearchService.Sort;
import ar.edu.uba.fiuba.connect.forum.infrastructure.PostRepository;
import ar.edu.uba.fiuba.connect.notification.application.NotificationService;
import ar.edu.uba.fiuba.connect.notification.domain.NotificationType;
import ar.edu.uba.fiuba.connect.storage.ImageOptimizerService;
import ar.edu.uba.fiuba.connect.storage.StorageService;
import ar.edu.uba.fiuba.connect.user.domain.User;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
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

        StringBuilder where = new StringBuilder(" WHERE p.subject_code = ?");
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
        String where = "WHERE COALESCE(p.type, 'QUESTION') <> 'MATERIAL' "
                + "AND NOT EXISTS (SELECT 1 FROM comments c WHERE c.post_id = p.id) "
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

    /** Detalle de una publicación. Registra la visita en el grafo de recomendación. */
    @Transactional
    public PostDetailDto detail(Long postId, Long userId) {
        PostDetailDto dto = loadDetail(postId, userId);
        if (!dto.can_mark_outdated()) {
            interactions.record(userId, postId, Interaction.VIEWED);
        }
        return dto;
    }

    private PostDetailDto loadDetail(Long postId, Long userId) {
        List<PostDetailDto> rows = db.query("SELECT " + DETAIL_COLUMNS + " " + FROM_POSTS + " WHERE p.id = ?", (rs, n) -> {
            PostSummaryDto s = ForumPostMapper.summary(rs, n);
            return new PostDetailDto(s.id(), s.type(), s.title(), rs.getString("body"), s.excerpt(), s.author(), s.created_at(),
                    s.subject(), s.professorship(), s.topic(), s.material_kind(), s.comments_count(), s.likes_count(),
                    s.dislikes_count(), s.vote_by_me(), List.of(), List.of(), s.outdated(), s.author().id().equals(userId), List.of());
        }, userId, postId);
        if (rows.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Publicación no encontrada");
        }
        PostDetailDto base = rows.get(0);
        List<LinkDto> links = db.query("SELECT id, url FROM post_links WHERE post_id = ? ORDER BY id",
                (rs, n) -> new LinkDto(rs.getLong("id"), rs.getString("url")), postId);
        List<FileDto> files = db.query("SELECT id, file_name, file_path, mime_type, size_bytes FROM post_files WHERE post_id = ? ORDER BY id",
                (rs, n) -> new FileDto(rs.getLong("id"), rs.getString("file_name"), rs.getString("file_path"),
                        rs.getString("mime_type"), rs.getLong("size_bytes")), postId);
        List<TagRefDto> tags = tagsFor(List.of(postId)).getOrDefault(postId, List.of());
        return new PostDetailDto(base.id(), base.type(), base.title(), base.body(), base.excerpt(), base.author(), base.created_at(),
                base.subject(), base.professorship(), base.topic(), base.material_kind(), base.comments_count(), base.likes_count(),
                base.dislikes_count(), base.vote_by_me(), links, files, base.outdated(), base.can_mark_outdated(), tags);
    }

    @Transactional(readOnly = true)
    public List<CommentDto> comments(Long postId, Long userId) {
        requirePost(postId);
        return db.query("SELECT c.id, c.body, c.created_at, u.id AS author_id, pd.first_name, pd.last_name, pd.avatar_url, "
                + "COUNT(cr.id) FILTER (WHERE cr.vote_type = 'LIKE') AS likes_count, "
                + "COUNT(cr.id) FILTER (WHERE cr.vote_type = 'DISLIKE') AS dislikes_count, "
                + "MAX(cr.vote_type) FILTER (WHERE cr.user_id = ?) AS vote_by_me "
                + "FROM comments c JOIN users u ON u.id = c.author_id LEFT JOIN personal_data pd ON pd.user_id = u.id "
                + "LEFT JOIN content_ratings cr ON cr.content_type = 'COMMENT' AND cr.content_id = c.id "
                + "WHERE c.post_id = ? GROUP BY c.id, u.id, pd.first_name, pd.last_name, pd.avatar_url "
                + "ORDER BY likes_count DESC, (COUNT(cr.id) FILTER (WHERE cr.vote_type = 'LIKE') - COUNT(cr.id) FILTER (WHERE cr.vote_type = 'DISLIKE')) DESC, c.created_at ASC",
                (rs, n) -> {
                    long authorId = rs.getLong("author_id");
                    AuthorDto author = new AuthorDto(authorId,
                            ForumPostMapper.authorName(rs.getString("first_name"), rs.getString("last_name")), rs.getString("avatar_url"));
                    return new CommentDto(rs.getLong("id"), author, rs.getString("body"),
                            rs.getTimestamp("created_at").toInstant().atOffset(ZoneOffset.UTC), authorId == userId,
                            rs.getInt("likes_count"), rs.getInt("dislikes_count"), rs.getString("vote_by_me"));
                }, userId, postId);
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
                    + "JOIN posts p ON p.id = pt.post_id WHERE p.subject_code = ?");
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

    @Transactional
    public CommentDto addComment(Long postId, User user, String body) {
        Map<String, Object> postInfo = requirePostInfo(postId);
        Long postAuthorId = ((Number) postInfo.get("author_id")).longValue();
        String postSubjectCode = (String) postInfo.get("subject_code");
        String postTitle = (String) postInfo.get("title");
        Map<String, Object> row = db.queryForMap(
                "INSERT INTO comments (post_id, author_id, body, created_at) VALUES (?, ?, ?, now()) RETURNING id, created_at",
                postId, user.getId(), body);
        Long commentId = ((Number) row.get("id")).longValue();
        var createdAt = ((java.sql.Timestamp) row.get("created_at")).toInstant().atOffset(ZoneOffset.UTC);

        Map<String, Object> authorRow = db.queryForMap(
                "SELECT pd.first_name, pd.last_name, pd.avatar_url FROM users u LEFT JOIN personal_data pd ON pd.user_id = u.id WHERE u.id = ?",
                user.getId());
        String authorName = ForumPostMapper.authorName((String) authorRow.get("first_name"), (String) authorRow.get("last_name"));

        if (!user.getId().equals(postAuthorId)) {
            postRepository.findById(postId).ifPresent(post -> notificationService.notifyUser(
                    post.getAuthor(), NotificationType.CONTENT_COMMENTED, "Nuevo comentario en tu publicación",
                    authorName + " comentó en \"" + post.getTitle() + "\"", "/foros/p/" + postId, user,
                    "comment_" + commentId, post, null));
        }
        String preview = body.replace("\r\n", "\n").replace("\r", "\n").trim();
        if (preview.length() > 220) {
            preview = preview.substring(0, 219).trim() + "…";
        }
        activityService.logActivity(user.getId(), "COMMENT_CREATED", "COMMENT", commentId, postSubjectCode,
                Map.of("target_title", postTitle, "post_id", postId, "post_title", postTitle, "quote_preview", preview));
        interactions.record(user.getId(), postId, Interaction.COMMENTED);
        return new CommentDto(commentId, new AuthorDto(user.getId(), authorName, (String) authorRow.get("avatar_url")),
                body, createdAt, true, 0, 0, null);
    }

    /** Edita un comentario propio. Devuelve el cuerpo guardado (ya normalizado). */
    @Transactional
    public String updateComment(Long postId, Long commentId, User user, String body) {
        List<Long> authors = db.queryForList("SELECT author_id FROM comments WHERE id = ? AND post_id = ?", Long.class, commentId, postId);
        if (authors.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Comentario no encontrado");
        if (!authors.get(0).equals(user.getId())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "No autorizado para editar este comentario");
        }
        db.update("UPDATE comments SET body = ? WHERE id = ?", body, commentId);
        return body;
    }

    @Transactional
    public void deleteComment(Long postId, Long commentId, User user) {
        List<Long> authors = db.queryForList("SELECT author_id FROM comments WHERE id = ? AND post_id = ?", Long.class, commentId, postId);
        if (authors.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Comentario no encontrado");
        if (!authors.get(0).equals(user.getId())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "No autorizado para eliminar este comentario");
        }
        db.update("DELETE FROM activity_log WHERE action_type = 'COMMENT_CREATED' AND target_type = 'COMMENT' AND target_id = ?", commentId);
        db.update("DELETE FROM content_ratings WHERE content_type = 'COMMENT' AND content_id = ?", commentId);
        db.update("DELETE FROM comments WHERE id = ?", commentId);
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
