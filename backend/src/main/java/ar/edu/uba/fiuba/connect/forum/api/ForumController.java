package ar.edu.uba.fiuba.connect.forum.api;

import ar.edu.uba.fiuba.connect.forum.application.ForumSearchService.Sort;
import ar.edu.uba.fiuba.connect.forum.domain.ForumSubject;
import ar.edu.uba.fiuba.connect.forum.domain.Professorship;
import ar.edu.uba.fiuba.connect.forum.domain.ProfessorshipProfessor;
import ar.edu.uba.fiuba.connect.forum.domain.Topic;
import ar.edu.uba.fiuba.connect.forum.infrastructure.ForumSubjectCodeRepository;
import ar.edu.uba.fiuba.connect.forum.infrastructure.ForumSubjectRepository;
import ar.edu.uba.fiuba.connect.forum.infrastructure.PostRepository;
import ar.edu.uba.fiuba.connect.forum.infrastructure.ProfessorshipProfessorRepository;
import ar.edu.uba.fiuba.connect.forum.infrastructure.ProfessorshipRepository;
import ar.edu.uba.fiuba.connect.forum.infrastructure.TopicRepository;
import ar.edu.uba.fiuba.connect.activity.application.ActivityService;
import ar.edu.uba.fiuba.connect.notification.application.NotificationService;
import ar.edu.uba.fiuba.connect.notification.domain.NotificationType;
import ar.edu.uba.fiuba.connect.storage.ImageOptimizerService;
import ar.edu.uba.fiuba.connect.storage.StorageService;
import ar.edu.uba.fiuba.connect.user.domain.User;
import ar.edu.uba.fiuba.connect.user.infrastructure.UserRepository;
import ar.edu.uba.fiuba.connect.forum.application.ForumAccessService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.web.bind.annotation.*;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;
import ar.edu.uba.fiuba.connect.user.api.ProfileDtos;

import java.io.IOException;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.*;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/forums")
@Tag(name = "Foros", description = "Catálogos de foros académicos")
public class ForumController {

    private final ForumSubjectRepository forumSubjectRepository;
    private final ForumSubjectCodeRepository forumSubjectCodeRepository;
    private final ProfessorshipRepository professorshipRepository;
    private final ProfessorshipProfessorRepository professorshipProfessorRepository;
    private final TopicRepository topicRepository;
    private final ForumAccessService access;
    private final JdbcTemplate jdbcTemplate;
    private final StorageService storageService;
    private final ImageOptimizerService imageOptimizerService;
    private final NotificationService notificationService;
    private final PostRepository postRepository;
    private final UserRepository userRepository;
    private final ActivityService activityService;

    public ForumController(ForumSubjectRepository forumSubjectRepository,
                           ForumSubjectCodeRepository forumSubjectCodeRepository,
                           ProfessorshipRepository professorshipRepository,
                           ProfessorshipProfessorRepository professorshipProfessorRepository,
                           TopicRepository topicRepository,
                           ForumAccessService access,
                           JdbcTemplate jdbcTemplate,
                           StorageService storageService,
                           ImageOptimizerService imageOptimizerService,
                           NotificationService notificationService,
                           PostRepository postRepository,
                           UserRepository userRepository,
                           ActivityService activityService) {
        this.forumSubjectRepository = forumSubjectRepository;
        this.forumSubjectCodeRepository = forumSubjectCodeRepository;
        this.professorshipRepository = professorshipRepository;
        this.professorshipProfessorRepository = professorshipProfessorRepository;
        this.topicRepository = topicRepository;
        this.access = access;
        this.jdbcTemplate = jdbcTemplate;
        this.storageService = storageService;
        this.imageOptimizerService = imageOptimizerService;
        this.notificationService = notificationService;
        this.postRepository = postRepository;
        this.userRepository = userRepository;
        this.activityService = activityService;
    }

    private void requireOnboarding(OidcUser user) {
        access.requireCompleted(user.getSubject());
    }

    @GetMapping("/subjects")
    @Operation(summary = "Listar materias de foro")
    @ApiResponse(responseCode = "200", description = "Catálogo de materias del foro")
    public List<SubjectDto> getSubjects(@AuthenticationPrincipal OidcUser user) {
        requireOnboarding(user);
        return forumSubjectRepository.findAll().stream()
                .map(s -> new SubjectDto(s.getCode(), s.getName()))
                .collect(Collectors.toList());
    }

    @GetMapping("/subjects/{code}/professorships")
    @Operation(summary = "Profesorados de una materia")
    @ApiResponse(responseCode = "200", description = "Lista de profesorados")
    @ApiResponse(responseCode = "404", description = "Materia inexistente")
    public List<ProfessorshipDto> getProfessorshipsBySubject(@PathVariable String code,
                                                             @AuthenticationPrincipal OidcUser user) {
        requireOnboarding(user);
        ForumSubject subject = forumSubjectRepository.findById(code)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Materia no encontrada"));
        List<Professorship> list = professorshipRepository.findAll().stream()
                .filter(p -> p.getSubject().getCode().equals(code))
                .collect(Collectors.toList());
        return list.stream().map(p -> toProfessorshipDto(p, subject)).collect(Collectors.toList());
    }

    @GetMapping("/subjects/{code}/topics")
    @Operation(summary = "Temas de una materia")
    @ApiResponse(responseCode = "200", description = "Lista de temas ordenados por posición")
    @ApiResponse(responseCode = "404", description = "Materia inexistente")
    public List<TopicDto> getTopicsBySubject(@PathVariable String code,
                                             @AuthenticationPrincipal OidcUser user) {
        requireOnboarding(user);
        ForumSubject subject = forumSubjectRepository.findById(code)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Materia no encontrada"));
        List<Topic> list = topicRepository.findAll().stream()
                .filter(t -> t.getSubject().getCode().equals(code))
                .sorted((a, b) -> Integer.compare(a.getPosition(), b.getPosition()))
                .collect(Collectors.toList());
        return list.stream()
                .map(t -> new TopicDto(t.getId(), t.getName()))
                .collect(Collectors.toList());
    }

    @GetMapping("/professorships")
    @Operation(summary = "Listado de foros con separación mine/others")
    public ProfessorshipsResponse getProfessorships(@AuthenticationPrincipal OidcUser user) {
        User appUser = access.requireCompleted(user.getSubject());
        Long userId = appUser.getId();

        List<String> inProgressCodes = jdbcTemplate.queryForList(
                "SELECT subject_code FROM academic_subject_courses WHERE user_id = ? AND state = 'IN_PROGRESS'",
                String.class, userId);

        Set<String> forumSubjectCodes = new HashSet<>();
        if (!inProgressCodes.isEmpty()) {
            String inPlaceholders = String.join(",", Collections.nCopies(inProgressCodes.size(), "?"));
            String sql = "SELECT forum_subject_code FROM forum_subject_codes WHERE code IN (" + inPlaceholders + ")";
            List<String> mapped = jdbcTemplate.queryForList(sql, String.class, inProgressCodes.toArray());
            forumSubjectCodes.addAll(mapped);
        }

        Map<Long, List<String>> profToProfessors = new HashMap<>();
        List<ProfessorshipProfessor> profs = professorshipProfessorRepository.findAll();
        for (ProfessorshipProfessor pp : profs) {
            profToProfessors.computeIfAbsent(pp.getProfessorship().getId(), k -> new ArrayList<>())
                    .add(pp.getProfessorName());
        }

        Map<String, ForumSubject> subjectCache = forumSubjectRepository.findAll().stream()
                .collect(Collectors.toMap(ForumSubject::getCode, s -> s));

        List<ProfessorshipDto> mine = new ArrayList<>();
        List<ProfessorshipDto> others = new ArrayList<>();

        for (Professorship p : professorshipRepository.findAll()) {
            String subjCode = p.getSubject().getCode();
            ForumSubject subj = subjectCache.get(subjCode);
            if (subj == null) continue;
            int postsCount = jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM posts WHERE subject_code = ? AND professorship_id = ?",
                    Integer.class, subjCode, p.getId());
            ProfessorshipDto dto = new ProfessorshipDto(
                    p.getId(),
                    p.getName(),
                    new SubjectDto(subj.getCode(), subj.getName()),
                    profToProfessors.getOrDefault(p.getId(), List.of()),
                    postsCount
            );
            if (forumSubjectCodes.contains(subjCode)) {
                mine.add(dto);
            } else {
                others.add(dto);
            }
        }

        return new ProfessorshipsResponse(mine, others);
    }

    @GetMapping("/posts")
    @Operation(summary = "Listar publicaciones con filtros")
    public PageResponse<PostSummaryDto> getPosts(
            @RequestParam String subject_code,
            @RequestParam(required = false) Long professorship_id,
            @RequestParam(required = false) Long topic_id,
            @RequestParam(required = false) String type,
            @RequestParam(required = false) String material_kind,
            @RequestParam(defaultValue = "NEWEST") Sort sort,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @AuthenticationPrincipal OidcUser user) {
        User appUser = access.requireCompleted(user.getSubject());
        Long userId = appUser.getId();
        if (subject_code == null || subject_code.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "subject_code es obligatorio");
        }
        if (size <= 0 || size > 50) size = 20;
        if (page < 0) page = 0;
        ForumSubject subject = forumSubjectRepository.findById(subject_code)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Materia no encontrada"));
        if (professorship_id != null) {
            boolean exists = jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM professorships WHERE id = ? AND subject_code = ?", Integer.class, professorship_id, subject_code) > 0;
            if (!exists) {
                throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Cátedra no encontrada");
            }
        }
        if (topic_id != null) {
            boolean exists = jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM topics WHERE id = ? AND subject_code = ?", Integer.class, topic_id, subject_code) > 0;
            if (!exists) {
                throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Tema no encontrado");
            }
        }
        StringBuilder where = new StringBuilder("WHERE p.subject_code = ?");
        List<Object> params = new ArrayList<>();
        params.add(subject_code);
        if (professorship_id != null) {
            where.append(" AND (p.professorship_id = ? OR (p.professorship_id IS NULL AND p.type = 'MATERIAL'))");
            params.add(professorship_id);
        }
        if (topic_id != null) {
            where.append(" AND p.topic_id = ?");
            params.add(topic_id);
        }
        if (type != null && !type.isBlank()) {
            if (!type.equals("QUESTION") && !type.equals("MATERIAL")) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "type inválido");
            }
            where.append(" AND p.type = ?");
            params.add(type);
        }
        if (material_kind != null && !material_kind.isBlank()) {
            if (!material_kind.equals("APUNTE") && !material_kind.equals("EJERCICIO_RESUELTO") && !material_kind.equals("RESUMEN") && !material_kind.equals("EXAMEN_RESUELTO") && !material_kind.equals("OTRO")) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "material_kind inválido");
            }
            where.append(" AND p.material_kind = ?");
            params.add(material_kind);
        }
        String baseFrom = "FROM posts p JOIN forum_subjects fs ON fs.code = p.subject_code LEFT JOIN professorships pr ON pr.id = p.professorship_id AND pr.subject_code = p.subject_code LEFT JOIN topics t ON t.id = p.topic_id AND t.subject_code = p.subject_code JOIN users u ON u.id = p.author_id LEFT JOIN personal_data pd ON pd.user_id = u.id";
        String countSql = "SELECT COUNT(*) " + baseFrom + " " + where;
        int totalElements = jdbcTemplate.queryForObject(countSql, Integer.class, params.toArray());
        String dataSql = "SELECT p.id, p.type, p.title, SUBSTRING(p.body FROM 1 FOR 200) AS excerpt, p.outdated, p.created_at, p.subject_code, fs.name AS subject_name, p.professorship_id, pr.name AS professorship_name, p.topic_id, t.name AS topic_name, p.material_kind, u.id AS author_id, pd.first_name, pd.last_name, pd.avatar_url, (SELECT COUNT(*) FROM comments c WHERE c.post_id = p.id) AS comments_count, (SELECT COUNT(*) FROM content_ratings cr WHERE (cr.content_type = 'POST_QUESTION' OR cr.content_type = 'POST_MATERIAL') AND cr.content_id = p.id AND cr.vote_type = 'LIKE') AS likes_count, (SELECT COUNT(*) FROM content_ratings cr WHERE (cr.content_type = 'POST_QUESTION' OR cr.content_type = 'POST_MATERIAL') AND cr.content_id = p.id AND cr.vote_type = 'DISLIKE') AS dislikes_count, (SELECT cr.vote_type FROM content_ratings cr WHERE (cr.content_type = 'POST_QUESTION' OR cr.content_type = 'POST_MATERIAL') AND cr.content_id = p.id AND cr.user_id = ?) AS vote_by_me " + baseFrom + " " + where;
        String profPriority = professorship_id != null
                ? "CASE WHEN professorship_id IS NOT NULL THEN 0 ELSE 1 END, "
                : "";
        String orderBy = switch (sort) {
            case NEWEST -> profPriority + "created_at DESC, id DESC";
            case RELEVANCE, RATING ->
                    profPriority + "likes_count - dislikes_count DESC, created_at DESC, id DESC";
        };
        dataSql = "SELECT * FROM (" + dataSql + ") ranked ORDER BY "
                + orderBy + " LIMIT ? OFFSET ?";
        List<Object> dataParams = new ArrayList<>();
        dataParams.add(userId);
        dataParams.addAll(params);
        dataParams.add(size);
        dataParams.add(page * size);
        List<PostSummaryDto> items = jdbcTemplate.query(dataSql, ForumPostMapper::summary, dataParams.toArray());
        int totalPages = (int) Math.ceil((double) totalElements / size);
        return new PageResponse<>(items, page, size, totalElements, totalPages);
    }

    public record OutdatedRequest(Boolean outdated) {}

    @PatchMapping("/posts/{id}/outdated")
    @Transactional
    @Operation(summary = "Marcar o desmarcar una publicación propia como desactualizada")
    public ResponseEntity<Void> setOutdated(
            @PathVariable Long id,
            @RequestBody OutdatedRequest request,
            @AuthenticationPrincipal OidcUser user) {
        User appUser = access.requireCompleted(user.getSubject());
        if (request.outdated() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "outdated es obligatorio");
        }
        List<Long> authors = jdbcTemplate.queryForList(
                "SELECT author_id FROM posts WHERE id = ?", Long.class, id);
        if (authors.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Publicación no encontrada");
        }
        if (!authors.get(0).equals(appUser.getId())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Solo el autor puede cambiar esta marca");
        }
        jdbcTemplate.update("UPDATE posts SET outdated = ? WHERE id = ? AND author_id = ?",
                request.outdated(), id, appUser.getId());
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/posts/{id}")
    @Operation(summary = "Obtener publicación por id")
    public PostDetailDto getPostById(@PathVariable Long id, @AuthenticationPrincipal OidcUser user) {
        User appUser = access.requireCompleted(user.getSubject());
        Long userId = appUser.getId();
        String sql = "SELECT p.id, p.type, p.title, p.body, p.outdated, p.created_at, p.subject_code, fs.name AS subject_name, p.professorship_id, pr.name AS professorship_name, p.topic_id, t.name AS topic_name, p.material_kind, u.id AS author_id, pd.first_name, pd.last_name, pd.avatar_url, (SELECT COUNT(*) FROM comments c WHERE c.post_id = p.id) AS comments_count, (SELECT COUNT(*) FROM content_ratings cr WHERE (cr.content_type = 'POST_QUESTION' OR cr.content_type = 'POST_MATERIAL') AND cr.content_id = p.id AND cr.vote_type = 'LIKE') AS likes_count, (SELECT COUNT(*) FROM content_ratings cr WHERE (cr.content_type = 'POST_QUESTION' OR cr.content_type = 'POST_MATERIAL') AND cr.content_id = p.id AND cr.vote_type = 'DISLIKE') AS dislikes_count, (SELECT cr.vote_type FROM content_ratings cr WHERE (cr.content_type = 'POST_QUESTION' OR cr.content_type = 'POST_MATERIAL') AND cr.content_id = p.id AND cr.user_id = ?) AS vote_by_me FROM posts p JOIN forum_subjects fs ON fs.code = p.subject_code LEFT JOIN professorships pr ON pr.id = p.professorship_id AND pr.subject_code = p.subject_code LEFT JOIN topics t ON t.id = p.topic_id AND t.subject_code = p.subject_code JOIN users u ON u.id = p.author_id LEFT JOIN personal_data pd ON pd.user_id = u.id WHERE p.id = ?";
        var rows = jdbcTemplate.queryForList(sql, userId, id);
        if (rows.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Publicación no encontrada");
        }
        Map<String, Object> r = rows.get(0);
        Long postId = ((Number) r.get("id")).longValue();
        String typeVal = (String) r.get("type");
        String title = (String) r.get("title");
        String body = (String) r.get("body");
        OffsetDateTime createdAt = ((java.sql.Timestamp) r.get("created_at")).toInstant().atOffset(ZoneOffset.UTC);
        String subjCode = (String) r.get("subject_code");
        String subjName = (String) r.get("subject_name");
        Long profId = r.get("professorship_id") != null ? ((Number) r.get("professorship_id")).longValue() : null;
        String profName = (String) r.get("professorship_name");
        Long topicId = r.get("topic_id") != null ? ((Number) r.get("topic_id")).longValue() : null;
        String topicName = (String) r.get("topic_name");
        String materialKind = (String) r.get("material_kind");
        Long authorId = ((Number) r.get("author_id")).longValue();
        String first = (String) r.get("first_name");
        String last = (String) r.get("last_name");
        String avatar = (String) r.get("avatar_url");
        String authorName = ForumPostMapper.authorName(first, last);
        AuthorDto author = new AuthorDto(authorId, authorName, avatar);
        SubjectDto sub = new SubjectDto(subjCode, subjName);
        ProfessorshipDto profDto = profId != null ? new ProfessorshipDto(profId, profName, sub, List.of(), 0) : null;
        TopicDto topicDto = topicId != null ? new TopicDto(topicId, topicName) : null;
        int commentsCount = ((Number) r.get("comments_count")).intValue();
        int likesCount = ((Number) r.get("likes_count")).intValue();
        int dislikesCount = ((Number) r.get("dislikes_count")).intValue();
        String voteByMe = (String) r.get("vote_by_me");
        List<LinkDto> links = jdbcTemplate.query("SELECT id, url FROM post_links WHERE post_id = ?", (rs, rowNum) -> new LinkDto(rs.getLong("id"), rs.getString("url")), id);
        List<FileDto> files = jdbcTemplate.query("SELECT id, file_name, file_path, mime_type, size_bytes FROM post_files WHERE post_id = ?", (rs, rowNum) -> new FileDto(rs.getLong("id"), rs.getString("file_name"), rs.getString("file_path"), rs.getString("mime_type"), rs.getLong("size_bytes")), id);
        String excerpt = body != null && body.length() > 200 ? body.substring(0,200) : body;
        return new PostDetailDto(postId, typeVal, title, body, excerpt, author, createdAt, sub, profDto, topicDto, materialKind, commentsCount, likesCount, dislikesCount, voteByMe, links, files, (Boolean) r.get("outdated"), authorId.equals(userId));
    }

    @PostMapping("/posts/{postId}/files")
    @Transactional
    @Operation(summary = "Subir archivo adjunto a una publicación")
    public ResponseEntity<?> uploadPostFile(
            @PathVariable Long postId,
            @RequestParam("file") MultipartFile file,
            @AuthenticationPrincipal OidcUser user) {
        User appUser = access.requireCompleted(user.getSubject());

        List<Long> authors = jdbcTemplate.queryForList("SELECT author_id FROM posts WHERE id = ?", Long.class, postId);
        if (authors.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Publicación no encontrada");
        }
        if (!authors.get(0).equals(appUser.getId())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Solo el autor puede adjuntar archivos a esta publicación");
        }

        if (file == null || file.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "El archivo no puede estar vacío");
        }

        try {
            var processed = imageOptimizerService.processPostFile(file);
            String fileUuid = UUID.randomUUID().toString();
            String fileKey = "posts/" + postId + "/" + fileUuid + "." + processed.extension();

            storageService.uploadFile(fileKey, processed.inputStream(), processed.sizeBytes(), processed.contentType());

            String sql = """
                INSERT INTO post_files (post_id, file_name, file_path, mime_type, size_bytes)
                VALUES (?, ?, ?, ?, ?)
                RETURNING id
            """;

            Long fileId = jdbcTemplate.queryForObject(
                    sql,
                    Long.class,
                    postId,
                    file.getOriginalFilename(),
                    fileKey,
                    processed.contentType(),
                    processed.sizeBytes()
            );

            FileDto dto = new FileDto(fileId, file.getOriginalFilename(), fileKey, processed.contentType(), processed.sizeBytes());
            return ResponseEntity.status(HttpStatus.CREATED).body(dto);

        } catch (IOException e) {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "Error al procesar el archivo adjunto", e);
        }
    }

    @DeleteMapping("/posts/{postId}/files/{fileId}")
    @Transactional
    @Operation(summary = "Eliminar archivo adjunto de una publicación")
    public ResponseEntity<Void> deletePostFile(
            @PathVariable Long postId,
            @PathVariable Long fileId,
            @AuthenticationPrincipal OidcUser user) {
        User appUser = access.requireCompleted(user.getSubject());

        List<Long> authors = jdbcTemplate.queryForList("SELECT author_id FROM posts WHERE id = ?", Long.class, postId);
        if (authors.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Publicación no encontrada");
        }
        if (!authors.get(0).equals(appUser.getId())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Solo el autor puede eliminar archivos de esta publicación");
        }

        List<String> paths = jdbcTemplate.queryForList(
                "SELECT file_path FROM post_files WHERE id = ? AND post_id = ?", String.class, fileId, postId);

        if (paths.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Archivo adjunto no encontrado");
        }

        String filePath = paths.get(0);
        storageService.deleteFile(filePath);

        jdbcTemplate.update("DELETE FROM post_files WHERE id = ? AND post_id = ?", fileId, postId);

        return ResponseEntity.noContent().build();
    }

    @GetMapping("/posts/{id}/comments")
    @Operation(summary = "Listar comentarios de una publicación")
    public List<CommentDto> getPostComments(@PathVariable Long id, @AuthenticationPrincipal OidcUser user) {
        User appUser = access.requireCompleted(user.getSubject());
        Long userId = appUser.getId();
        boolean exists = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM posts WHERE id = ?", Integer.class, id) > 0;
        if (!exists) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Publicación no encontrada");
        }
        String sql = "SELECT c.id, c.body, c.created_at, u.id AS author_id, pd.first_name, pd.last_name, pd.avatar_url, (SELECT COUNT(*) FROM content_ratings cr WHERE cr.content_type = 'COMMENT' AND cr.content_id = c.id AND cr.vote_type = 'LIKE') AS likes_count, (SELECT COUNT(*) FROM content_ratings cr WHERE cr.content_type = 'COMMENT' AND cr.content_id = c.id AND cr.vote_type = 'DISLIKE') AS dislikes_count, (SELECT cr.vote_type FROM content_ratings cr WHERE cr.content_type = 'COMMENT' AND cr.content_id = c.id AND cr.user_id = ?) AS vote_by_me FROM comments c JOIN users u ON u.id = c.author_id LEFT JOIN personal_data pd ON pd.user_id = u.id WHERE c.post_id = ? ORDER BY c.created_at ASC";
        return jdbcTemplate.query(sql, (rs, rowNum) -> {
            Long commentId = rs.getLong("id");
            String body = rs.getString("body");
            OffsetDateTime createdAt = rs.getTimestamp("created_at").toInstant().atOffset(ZoneOffset.UTC);
            Long authorId = rs.getLong("author_id");
            String first = rs.getString("first_name");
            String last = rs.getString("last_name");
            String avatar = rs.getString("avatar_url");
            String authorName = ForumPostMapper.authorName(first, last);
            AuthorDto author = new AuthorDto(authorId, authorName, avatar);
            boolean canDelete = authorId.equals(userId);
            return new CommentDto(commentId, author, body, createdAt, canDelete, rs.getInt("likes_count"), rs.getInt("dislikes_count"), rs.getString("vote_by_me"));
        }, userId, id);
    }

    @PostMapping("/posts/{id}/comments")
    @Transactional
    @Operation(summary = "Crear comentario")
    public ResponseEntity<?> createComment(@PathVariable Long id, @AuthenticationPrincipal OidcUser user, @RequestBody CreateCommentRequest req) {
        User appUser = access.requireCompleted(user.getSubject());
        Long userId = appUser.getId();

        boolean postExists = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM posts WHERE id = ?", Integer.class, id) > 0;
        if (!postExists) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Publicación no encontrada");
        }

        List<ProfileDtos.ValidationError> errors = new ArrayList<>();
        String bodyRaw = req.body();
        if (bodyRaw == null || bodyRaw.isBlank()) {
            errors.add(new ProfileDtos.ValidationError("body", "El cuerpo es obligatorio"));
        } else {
            String trimmed = bodyRaw.trim();
            if (trimmed.isBlank()) {
                errors.add(new ProfileDtos.ValidationError("body", "El cuerpo no puede estar vacío"));
            }
            if (trimmed.length() > 2000) {
                errors.add(new ProfileDtos.ValidationError("body", "El cuerpo no puede superar 2000 caracteres"));
            }
        }
        if (!errors.isEmpty()) {
            return ResponseEntity.badRequest().body(new ProfileDtos.ValidationErrors(errors));
        }

        String body = bodyRaw.trim();

        Long postAuthorId = jdbcTemplate.queryForObject("SELECT author_id FROM posts WHERE id = ?", Long.class, id);
        String insertCommentSql = "INSERT INTO comments (post_id, author_id, body, created_at) VALUES (?, ?, ?, now()) RETURNING id, created_at";
        Map<String, Object> commentRow = jdbcTemplate.queryForMap(insertCommentSql, id, userId, body);
        Long commentId = ((Number) commentRow.get("id")).longValue();
        java.sql.Timestamp createdTs = (java.sql.Timestamp) commentRow.get("created_at");
        OffsetDateTime createdAt = createdTs.toInstant().atOffset(ZoneOffset.UTC);

        String authorSql = "SELECT u.id AS author_id, pd.first_name, pd.last_name, pd.avatar_url FROM users u LEFT JOIN personal_data pd ON pd.user_id = u.id WHERE u.id = ?";
        Map<String, Object> authorRow = jdbcTemplate.queryForMap(authorSql, userId);
        Long authorId = ((Number) authorRow.get("author_id")).longValue();
        String first = (String) authorRow.get("first_name");
        String last = (String) authorRow.get("last_name");
        String avatar = (String) authorRow.get("avatar_url");
        String authorName = ForumPostMapper.authorName(first, last);

        if (!userId.equals(postAuthorId)) {
            userRepository.findById(postAuthorId).ifPresent(authorUser -> {
                postRepository.findById(id).ifPresent(postEntity -> {
                    notificationService.notifyUser(
                            authorUser,
                            NotificationType.CONTENT_COMMENTED,
                            "Nuevo comentario en tu publicación",
                            authorName + " comentó en \"" + postEntity.getTitle() + "\"",
                            "/foros/p/" + id,
                            appUser,
                            "comment_" + commentId,
                            postEntity,
                            null
                    );
                });
            });
        }

        AuthorDto author = new AuthorDto(authorId, authorName, avatar);
        CommentDto dto = new CommentDto(commentId, author, body, createdAt, true, 0, 0, null);

        activityService.logActivity(userId, "COMMENT_CREATED", "COMMENT", commentId, null, Map.of("target_title", "Comentario en publicación #" + id, "post_id", id));

        return ResponseEntity.status(HttpStatus.CREATED).body(dto);
    }

    @PutMapping("/posts/{id}/comments/{commentId}")
    @Operation(summary = "Editar comentario propio")
    public ResponseEntity<?> updateComment(@PathVariable Long id, @PathVariable Long commentId, @AuthenticationPrincipal OidcUser user, @RequestBody CreateCommentRequest req) {
        User appUser = access.requireCompleted(user.getSubject());

        List<Long> authors = jdbcTemplate.queryForList("SELECT author_id FROM comments WHERE id = ? AND post_id = ?", Long.class, commentId, id);
        if (authors.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Comentario no encontrado");
        }
        if (!authors.get(0).equals(appUser.getId())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "No autorizado para editar este comentario");
        }

        String body = req.body() == null ? "" : req.body().trim();
        if (body.isEmpty()) {
            return ResponseEntity.badRequest().body(new ProfileDtos.ValidationErrors(List.of(new ProfileDtos.ValidationError("body", "El comentario no puede estar vacío"))));
        }
        if (body.length() > 2000) {
            return ResponseEntity.badRequest().body(new ProfileDtos.ValidationErrors(List.of(new ProfileDtos.ValidationError("body", "El cuerpo no puede superar 2000 caracteres"))));
        }

        jdbcTemplate.update("UPDATE comments SET body = ? WHERE id = ?", body, commentId);
        return ResponseEntity.ok(Map.of("id", commentId, "body", body));
    }

    @DeleteMapping("/posts/{id}/comments/{commentId}")
    @Operation(summary = "Eliminar comentario")
    public ResponseEntity<Void> deleteComment(@PathVariable Long id, @PathVariable Long commentId, @AuthenticationPrincipal OidcUser user) {
        User appUser = access.requireCompleted(user.getSubject());
        Long userId = appUser.getId();

        Integer count = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM comments WHERE id = ? AND post_id = ?", Integer.class, commentId, id);
        if (count == null || count == 0) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Comentario no encontrado");
        }

        Long authorId = jdbcTemplate.queryForObject("SELECT author_id FROM comments WHERE id = ?", Long.class, commentId);
        if (!authorId.equals(userId)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "No autorizado para eliminar este comentario");
        }

        jdbcTemplate.update("DELETE FROM comments WHERE id = ?", commentId);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/posts/questions")
    @Operation(summary = "Crear consulta")
    public ResponseEntity<?> createQuestion(@AuthenticationPrincipal OidcUser user, @RequestBody CreateQuestionRequest req) {
        User appUser = access.requireCompleted(user.getSubject());
        Long userId = appUser.getId();
        List<ProfileDtos.ValidationError> errors = new ArrayList<>();
        String subjectCode = req.subject_code();
        Long professorshipId = req.professorship_id();
        Long topicId = req.topic_id();
        String title = req.title();
        String body = req.body();
        if (subjectCode == null || subjectCode.isBlank()) errors.add(new ProfileDtos.ValidationError("subject_code", "El código de materia es obligatorio"));
        if (professorshipId == null) errors.add(new ProfileDtos.ValidationError("professorship_id", "La cátedra es obligatoria"));
        if (topicId == null) errors.add(new ProfileDtos.ValidationError("topic_id", "El tema es obligatorio"));
        if (title == null || title.isBlank()) errors.add(new ProfileDtos.ValidationError("title", "El título es obligatorio"));
        else {
            String t = title.trim();
            if (t.isBlank()) errors.add(new ProfileDtos.ValidationError("title", "El título no puede estar vacío"));
            if (t.length() > 200) errors.add(new ProfileDtos.ValidationError("title", "El título no puede superar 200 caracteres"));
        }
        if (body == null || body.isBlank()) errors.add(new ProfileDtos.ValidationError("body", "El cuerpo es obligatorio"));
        else {
            String b = body.trim();
            if (b.isBlank()) errors.add(new ProfileDtos.ValidationError("body", "El cuerpo no puede estar vacío"));
            if (body.length() > 4000) errors.add(new ProfileDtos.ValidationError("body", "El cuerpo no puede superar los 4000 caracteres."));
        }
        if (!errors.isEmpty()) {
            return ResponseEntity.badRequest().body(new ProfileDtos.ValidationErrors(errors));
        }
        forumSubjectRepository.findById(subjectCode).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Materia no encontrada"));
        boolean profExists = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM professorships WHERE id = ? AND subject_code = ?", Integer.class, professorshipId, subjectCode) > 0;
        if (!profExists) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Cátedra no encontrada");
        boolean topicExists = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM topics WHERE id = ? AND subject_code = ?", Integer.class, topicId, subjectCode) > 0;
        if (!topicExists) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Tema no encontrado");
        String insertSql = "INSERT INTO posts (author_id, type, subject_code, professorship_id, topic_id, title, body, material_kind, created_at) VALUES (?, 'QUESTION', ?, ?, ?, ?, ?, NULL, now()) RETURNING id";
        Long postId = jdbcTemplate.queryForObject(insertSql, Long.class, userId, subjectCode, professorshipId, topicId, title.trim(), body.trim());
        postRepository.findById(postId).ifPresent(notificationService::notifyFollowersOfPost);
        activityService.logActivity(userId, "POST_CREATED", "POST", postId, subjectCode, Map.of("target_title", title.trim()));
        String detailSql = "SELECT p.id, p.type, p.title, p.body, p.outdated, p.created_at, p.subject_code, fs.name AS subject_name, p.professorship_id, pr.name AS professorship_name, p.topic_id, t.name AS topic_name, p.material_kind, u.id AS author_id, pd.first_name, pd.last_name, pd.avatar_url, (SELECT COUNT(*) FROM comments c WHERE c.post_id = p.id) AS comments_count, (SELECT COUNT(*) FROM content_ratings cr WHERE (cr.content_type = 'POST_QUESTION' OR cr.content_type = 'POST_MATERIAL') AND cr.content_id = p.id AND cr.vote_type = 'LIKE') AS likes_count, (SELECT COUNT(*) FROM content_ratings cr WHERE (cr.content_type = 'POST_QUESTION' OR cr.content_type = 'POST_MATERIAL') AND cr.content_id = p.id AND cr.vote_type = 'DISLIKE') AS dislikes_count, (SELECT cr.vote_type FROM content_ratings cr WHERE (cr.content_type = 'POST_QUESTION' OR cr.content_type = 'POST_MATERIAL') AND cr.content_id = p.id AND cr.user_id = ?) AS vote_by_me FROM posts p JOIN forum_subjects fs ON fs.code = p.subject_code LEFT JOIN professorships pr ON pr.id = p.professorship_id AND pr.subject_code = p.subject_code LEFT JOIN topics t ON t.id = p.topic_id AND t.subject_code = p.subject_code JOIN users u ON u.id = p.author_id LEFT JOIN personal_data pd ON pd.user_id = u.id WHERE p.id = ?";
        var rows = jdbcTemplate.queryForList(detailSql, userId, postId);
        Map<String, Object> r = rows.get(0);
        Long id = ((Number) r.get("id")).longValue();
        String typeVal = (String) r.get("type");
        String tTitle = (String) r.get("title");
        String tBody = (String) r.get("body");
        java.time.OffsetDateTime createdAt = ((java.sql.Timestamp) r.get("created_at")).toInstant().atOffset(ZoneOffset.UTC);
        String subjCode = (String) r.get("subject_code");
        String subjName = (String) r.get("subject_name");
        Long profId = r.get("professorship_id") != null ? ((Number) r.get("professorship_id")).longValue() : null;
        String profName = (String) r.get("professorship_name");
        Long topId = r.get("topic_id") != null ? ((Number) r.get("topic_id")).longValue() : null;
        String topName = (String) r.get("topic_name");
        String materialKind = (String) r.get("material_kind");
        Long authorId = ((Number) r.get("author_id")).longValue();
        String first = (String) r.get("first_name");
        String last = (String) r.get("last_name");
        String avatar = (String) r.get("avatar_url");
        String authorName = ForumPostMapper.authorName(first, last);
        AuthorDto author = new AuthorDto(authorId, authorName, avatar);
        SubjectDto sub = new SubjectDto(subjCode, subjName);
        ProfessorshipDto profDto = profId != null ? new ProfessorshipDto(profId, profName, sub, List.of(), 0) : null;
        TopicDto topicDto = topId != null ? new TopicDto(topId, topName) : null;
        int commentsCount = ((Number) r.get("comments_count")).intValue();
        int likesCount = ((Number) r.get("likes_count")).intValue();
        int dislikesCount = ((Number) r.get("dislikes_count")).intValue();
        String voteByMe = (String) r.get("vote_by_me");
        List<LinkDto> links = jdbcTemplate.query("SELECT id, url FROM post_links WHERE post_id = ?", (rs, rowNum) -> new LinkDto(rs.getLong("id"), rs.getString("url")), postId);
        String excerpt = tBody != null && tBody.length() > 200 ? tBody.substring(0,200) : tBody;
        PostDetailDto dto = new PostDetailDto(id, typeVal, tTitle, tBody, excerpt, author, createdAt, sub, profDto, topicDto, materialKind, commentsCount, likesCount, dislikesCount, voteByMe, links, List.of(), (Boolean) r.get("outdated"), authorId.equals(userId));
        return ResponseEntity.status(HttpStatus.CREATED).body(dto);
    }

    @PostMapping("/posts/materials")
    @Transactional
    @Operation(summary = "Crear material")
    public ResponseEntity<?> createMaterial(@AuthenticationPrincipal OidcUser user, @RequestBody CreateMaterialRequest req) {
        User appUser = access.requireCompleted(user.getSubject());
        Long userId = appUser.getId();
        List<ProfileDtos.ValidationError> errors = new ArrayList<>();
        
        String subjectCode = req.subject_code();
        Long professorshipId = req.professorship_id();
        Long topicId = req.topic_id();
        String title = req.title();
        String body = req.body();
        String materialKind = req.material_kind();

        if (subjectCode == null || subjectCode.isBlank()) errors.add(new ProfileDtos.ValidationError("subject_code", "El código de materia es obligatorio"));
        if (topicId == null) errors.add(new ProfileDtos.ValidationError("topic_id", "El tema es obligatorio"));
        if (title == null || title.isBlank()) errors.add(new ProfileDtos.ValidationError("title", "El título es obligatorio"));
        else {
            String t = title.trim();
            if (t.isBlank()) errors.add(new ProfileDtos.ValidationError("title", "El título no puede estar vacío"));
            if (t.length() > 200) errors.add(new ProfileDtos.ValidationError("title", "El título no puede superar 200 caracteres"));
        }
        if (body == null || body.isBlank()) errors.add(new ProfileDtos.ValidationError("body", "El cuerpo es obligatorio"));
        else {
            String b = body.trim();
            if (b.isBlank()) errors.add(new ProfileDtos.ValidationError("body", "El cuerpo no puede estar vacío"));
            if (body.length() > 4000) errors.add(new ProfileDtos.ValidationError("body", "El cuerpo no puede superar los 4000 caracteres."));
        }
        if (materialKind == null || materialKind.isBlank()) errors.add(new ProfileDtos.ValidationError("material_kind", "La clasificación es obligatoria"));
        else {
            if (!materialKind.equals("APUNTE") && !materialKind.equals("EJERCICIO_RESUELTO") && !materialKind.equals("RESUMEN") && !materialKind.equals("EXAMEN_RESUELTO") && !materialKind.equals("OTRO")) {
                errors.add(new ProfileDtos.ValidationError("material_kind", "La clasificación es inválida"));
            }
        }

        if (!errors.isEmpty()) {
            return ResponseEntity.badRequest().body(new ProfileDtos.ValidationErrors(errors));
        }

        forumSubjectRepository.findById(subjectCode).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Materia no encontrada"));
        if (professorshipId != null) {
            Integer profCount = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM professorships WHERE id = ?", Integer.class, professorshipId);
            if (profCount == 0) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Cátedra no encontrada");
            String profSubject = jdbcTemplate.queryForObject("SELECT subject_code FROM professorships WHERE id = ?", String.class, professorshipId);
            if (!profSubject.equals(subjectCode)) errors.add(new ProfileDtos.ValidationError("professorship_id", "La cátedra no pertenece a la materia"));
        }
        Integer topicCount = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM topics WHERE id = ?", Integer.class, topicId);
        if (topicCount == 0) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Tema no encontrado");
        String topicSubject = jdbcTemplate.queryForObject("SELECT subject_code FROM topics WHERE id = ?", String.class, topicId);
        if (!topicSubject.equals(subjectCode)) errors.add(new ProfileDtos.ValidationError("topic_id", "El tema no pertenece a la materia"));

        if (!errors.isEmpty()) {
            return ResponseEntity.badRequest().body(new ProfileDtos.ValidationErrors(errors));
        }

        String insertSql = "INSERT INTO posts (author_id, type, subject_code, professorship_id, topic_id, title, body, material_kind, created_at) VALUES (?, 'MATERIAL', ?, ?, ?, ?, ?, ?, now()) RETURNING id";
        Long postId = jdbcTemplate.queryForObject(insertSql, Long.class, userId, subjectCode, professorshipId, topicId, title.trim(), body.trim(), materialKind);
        postRepository.findById(postId).ifPresent(notificationService::notifyFollowersOfPost);
        activityService.logActivity(userId, "POST_CREATED", "POST", postId, subjectCode, Map.of("target_title", title.trim()));

        String detailSql = "SELECT p.id, p.type, p.title, p.body, p.outdated, p.created_at, p.subject_code, fs.name AS subject_name, p.professorship_id, pr.name AS professorship_name, p.topic_id, t.name AS topic_name, p.material_kind, u.id AS author_id, pd.first_name, pd.last_name, pd.avatar_url, (SELECT COUNT(*) FROM comments c WHERE c.post_id = p.id) AS comments_count, (SELECT COUNT(*) FROM content_ratings cr WHERE (cr.content_type = 'POST_QUESTION' OR cr.content_type = 'POST_MATERIAL') AND cr.content_id = p.id AND cr.vote_type = 'LIKE') AS likes_count, (SELECT COUNT(*) FROM content_ratings cr WHERE (cr.content_type = 'POST_QUESTION' OR cr.content_type = 'POST_MATERIAL') AND cr.content_id = p.id AND cr.vote_type = 'DISLIKE') AS dislikes_count, (SELECT cr.vote_type FROM content_ratings cr WHERE (cr.content_type = 'POST_QUESTION' OR cr.content_type = 'POST_MATERIAL') AND cr.content_id = p.id AND cr.user_id = ?) AS vote_by_me FROM posts p JOIN forum_subjects fs ON fs.code = p.subject_code LEFT JOIN professorships pr ON pr.id = p.professorship_id AND pr.subject_code = p.subject_code LEFT JOIN topics t ON t.id = p.topic_id AND t.subject_code = p.subject_code JOIN users u ON u.id = p.author_id LEFT JOIN personal_data pd ON pd.user_id = u.id WHERE p.id = ?";
        var rows = jdbcTemplate.queryForList(detailSql, userId, postId);
        Map<String, Object> r = rows.get(0);

        Long id = ((Number) r.get("id")).longValue();
        String typeVal = (String) r.get("type");
        String tTitle = (String) r.get("title");
        String tBody = (String) r.get("body");
        java.time.OffsetDateTime createdAt = ((java.sql.Timestamp) r.get("created_at")).toInstant().atOffset(ZoneOffset.UTC);
        String subjCode = (String) r.get("subject_code");
        String subjName = (String) r.get("subject_name");
        Long profId = r.get("professorship_id") != null ? ((Number) r.get("professorship_id")).longValue() : null;
        String profName = (String) r.get("professorship_name");
        Long topId = r.get("topic_id") != null ? ((Number) r.get("topic_id")).longValue() : null;
        String topName = (String) r.get("topic_name");
        String matKind = (String) r.get("material_kind");
        Long authorId = ((Number) r.get("author_id")).longValue();
        String first = (String) r.get("first_name");
        String last = (String) r.get("last_name");
        String avatar = (String) r.get("avatar_url");

        AuthorDto author = new AuthorDto(authorId, ForumPostMapper.authorName(first, last), avatar);
        SubjectDto sub = new SubjectDto(subjCode, subjName);
        ProfessorshipDto profDto = profId != null ? new ProfessorshipDto(profId, profName, sub, List.of(), 0) : null;
        TopicDto topicDto = topId != null ? new TopicDto(topId, topName) : null;
        int commentsCount = ((Number) r.get("comments_count")).intValue();
        int likesCount = ((Number) r.get("likes_count")).intValue();
        int dislikesCount = ((Number) r.get("dislikes_count")).intValue();
        String voteByMe = (String) r.get("vote_by_me");
        String excerpt = tBody != null && tBody.length() > 200 ? tBody.substring(0,200) : tBody;

        PostDetailDto dto = new PostDetailDto(id, typeVal, tTitle, tBody, excerpt, author, createdAt, sub, profDto, topicDto, matKind, commentsCount, likesCount, dislikesCount, voteByMe, List.of(), List.of(), (Boolean) r.get("outdated"), authorId.equals(userId));
        return ResponseEntity.status(HttpStatus.CREATED).body(dto);
    }

    @PostMapping("/posts")
    @Transactional
    @Operation(summary = "Crear publicación unificada (consulta o material)")
    public ResponseEntity<?> createPost(@AuthenticationPrincipal OidcUser user, @RequestBody CreatePostRequest req) {
        User appUser = access.requireCompleted(user.getSubject());
        Long userId = appUser.getId();
        List<ProfileDtos.ValidationError> errors = new ArrayList<>();

        String subjectCode = req.subject_code();
        Long professorshipId = req.professorship_id();
        String title = req.title();
        String body = req.body();
        List<String> tags = req.tags() == null ? List.of() : req.tags();
        List<String> links = req.links() == null ? List.of() : req.links();

        if (subjectCode == null || subjectCode.isBlank()) errors.add(new ProfileDtos.ValidationError("subject_code", "El código de materia es obligatorio"));
        if (title == null || title.isBlank()) errors.add(new ProfileDtos.ValidationError("title", "El título es obligatorio"));
        else {
            String t = title.trim();
            if (t.isBlank()) errors.add(new ProfileDtos.ValidationError("title", "El título no puede estar vacío"));
            if (t.length() > 200) errors.add(new ProfileDtos.ValidationError("title", "El título no puede superar 200 caracteres"));
        }
        if (body == null || body.isBlank()) errors.add(new ProfileDtos.ValidationError("body", "El cuerpo es obligatorio"));
        else {
            String b = body.trim();
            if (b.isBlank()) errors.add(new ProfileDtos.ValidationError("body", "El cuerpo no puede estar vacío"));
            if (body.length() > 4000) errors.add(new ProfileDtos.ValidationError("body", "El cuerpo no puede superar los 4000 caracteres."));
        }
        if (tags.size() > 8) errors.add(new ProfileDtos.ValidationError("tags", "Máximo 8 tags por publicación"));
        if (links.size() > 5) errors.add(new ProfileDtos.ValidationError("links", "Máximo 5 links por publicación"));

        if (!errors.isEmpty()) {
            return ResponseEntity.badRequest().body(new ProfileDtos.ValidationErrors(errors));
        }

        forumSubjectRepository.findById(subjectCode).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Materia no encontrada"));
        if (professorshipId != null) {
            Integer profCount = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM professorships WHERE id = ?", Integer.class, professorshipId);
            if (profCount == 0) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Cátedra no encontrada");
            String profSubject = jdbcTemplate.queryForObject("SELECT subject_code FROM professorships WHERE id = ?", String.class, professorshipId);
            if (!profSubject.equals(subjectCode)) errors.add(new ProfileDtos.ValidationError("professorship_id", "La cátedra no pertenece a la materia"));
        }

        if (!errors.isEmpty()) {
            return ResponseEntity.badRequest().body(new ProfileDtos.ValidationErrors(errors));
        }

        String insertSql = "INSERT INTO posts (author_id, subject_code, professorship_id, title, body, created_at) VALUES (?, ?, ?, ?, ?, now()) RETURNING id";
        Long postId = jdbcTemplate.queryForObject(insertSql, Long.class, userId, subjectCode, professorshipId, title.trim(), body.trim());

        // Insertar tags (creándolos si no existen)
        if (!tags.isEmpty()) {
            for (String tagInput : tags) {
                String tagSlug = normalizeTag(tagInput);
                if (tagSlug.isBlank()) continue;
                Long tagId = jdbcTemplate.queryForObject(
                        "INSERT INTO tags (slug, display_name, usage_count) VALUES (?, ?, 1) "
                                + "ON CONFLICT (slug) DO UPDATE SET usage_count = tags.usage_count + 1 "
                                + "RETURNING id",
                        Long.class, tagSlug, tagInput.trim()
                );
                jdbcTemplate.update(
                        "INSERT INTO post_tags (post_id, tag_id, created_at) VALUES (?, ?, now()) ON CONFLICT DO NOTHING",
                        postId, tagId
                );
            }
        }

        // Insertar links adjuntos
        if (!links.isEmpty()) {
            for (String linkUrl : links) {
                String url = linkUrl.trim();
                if (url.isBlank()) continue;
                jdbcTemplate.update(
                        "INSERT INTO post_links (post_id, url, created_at) VALUES (?, ?, now())",
                        postId, url
                );
            }
        }

        postRepository.findById(postId).ifPresent(notificationService::notifyFollowersOfPost);

        activityService.logActivity(userId, "POST_CREATED", "POST", postId, subjectCode, Map.of("target_title", title.trim()));

        return ResponseEntity.status(HttpStatus.CREATED).body(Map.of("id", postId));
    }

    private String normalizeTag(String input) {
        if (input == null || input.isBlank()) return "";
        String s = input.trim().toLowerCase(java.util.Locale.ROOT);
        s = java.text.Normalizer.normalize(s, java.text.Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "")
                .replaceAll("[^a-z0-9ñ]+", "-")
                .replaceAll("^-+|-+$", "");
        return s;
    }

    @GetMapping("/notifications")
    public PageResponse<NotificationDto> getNotifications(@AuthenticationPrincipal OidcUser user, @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        User appUser = access.requireCompleted(user.getSubject());
        if (size <= 0 || size > 50) size = 20;
        if (page < 0) page = 0;
        var paged = notificationService.getNotifications(appUser, false, page, size);
        List<NotificationDto> items = paged.items().stream().map(n -> {
            AuthorDto actor = n.actor() != null ? new AuthorDto(n.actor().id(), n.actor().name(), n.actor().avatarUrl()) : null;
            PostRef post = n.post() != null ? new PostRef(n.post().id(), n.post().title()) : new PostRef(0L, n.title());
            return new NotificationDto(n.id(), n.type(), actor, post, n.read(), n.created_at());
        }).collect(Collectors.toList());
        return new PageResponse<>(items, paged.page(), paged.size(), (int) paged.total_elements(), paged.total_pages());
    }

    @GetMapping("/notifications/unread-count")
    public UnreadCountDto getUnreadCount(@AuthenticationPrincipal OidcUser user) {
        User appUser = access.requireCompleted(user.getSubject());
        int count = notificationService.getUnreadCount(appUser);
        return new UnreadCountDto(count);
    }

    @PatchMapping("/notifications/{id}")
    public ResponseEntity<Void> markNotificationRead(@PathVariable Long id, @AuthenticationPrincipal OidcUser user) {
        User appUser = access.requireCompleted(user.getSubject());
        notificationService.markAsRead(appUser, id);
        return ResponseEntity.ok().build();
    }

    @PutMapping("/posts/{id}/rating")
    public RatingResponse ratePost(@PathVariable Long id, @RequestBody VoteRequest request, @AuthenticationPrincipal OidcUser user) {
        User appUser = access.requireCompleted(user.getSubject());
        Long userId = appUser.getId();
        var rows = jdbcTemplate.queryForList("SELECT type, title, author_id FROM posts WHERE id = ?", id);
        if (rows.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Publicación no encontrada");
        Map<String,Object> r = rows.get(0);
        Long authorId = ((Number) r.get("author_id")).longValue();
        if (!"LIKE".equals(request.vote()) && !"DISLIKE".equals(request.vote())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "vote inválido");
        }
        String contentType = ((String) r.get("type")) != null ? "POST_" + ((String) r.get("type")).toUpperCase() : "POST_QUESTION";
        jdbcTemplate.update("INSERT INTO content_ratings (content_type, content_id, user_id, vote_type, created_at) VALUES (?, ?, ?, ?, now()) ON CONFLICT (content_type, content_id, user_id) DO UPDATE SET vote_type = EXCLUDED.vote_type", contentType, id, userId, request.vote());
        activityService.logActivity(userId, "POST_RATED", "POST", id, null, Map.of("target_title", (String) r.get("title")));
        return voteCounts(id, request.vote());
    }

    @DeleteMapping("/posts/{id}/rating")
    public RatingResponse unratePost(@PathVariable Long id, @AuthenticationPrincipal OidcUser user) {
        User appUser = access.requireCompleted(user.getSubject());
        Long userId = appUser.getId();
        Integer exists = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM posts WHERE id = ?", Integer.class, id);
        if (exists == null || exists == 0) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Publicación no encontrada");
        var postRows = jdbcTemplate.queryForList("SELECT type FROM posts WHERE id = ?", id);
        if (!postRows.isEmpty()) {
            String contentType = "POST_" + ((String) postRows.get(0).get("type")).toUpperCase();
            jdbcTemplate.update("DELETE FROM content_ratings WHERE content_type = ? AND content_id = ? AND user_id = ?", contentType, id, userId);
        }
        return voteCounts(id, null);
    }

    private RatingResponse voteCounts(Long postId, String voteByMe) {
        Map<String, Object> counts = jdbcTemplate.queryForMap("SELECT COUNT(*) FILTER (WHERE vote_type = 'LIKE') AS likes_count, COUNT(*) FILTER (WHERE vote_type = 'DISLIKE') AS dislikes_count FROM content_ratings WHERE (content_type = 'POST_QUESTION' OR content_type = 'POST_MATERIAL') AND content_id = ?", postId);
        return new RatingResponse(((Number) counts.get("likes_count")).intValue(), ((Number) counts.get("dislikes_count")).intValue(), voteByMe);
    }

    @GetMapping("/tags")
    @Operation(summary = "Listar tags existentes, opcionalmente filtrados por materia")
    public List<TagDto> getTags(
            @RequestParam(required = false) String subject_code,
            @AuthenticationPrincipal OidcUser user) {
        requireOnboarding(user);
        if (subject_code != null && !subject_code.isBlank()) {
            return jdbcTemplate.query(
                "SELECT DISTINCT t.id, t.slug, t.display_name, t.usage_count FROM tags t " +
                "JOIN post_tags pt ON pt.tag_id = t.id " +
                "JOIN posts p ON p.id = pt.post_id " +
                "WHERE p.subject_code = ? " +
                "ORDER BY t.usage_count DESC, t.display_name",
                (rs, rowNum) -> new TagDto(rs.getLong("id"), rs.getString("slug"), rs.getString("display_name"), rs.getInt("usage_count")),
                subject_code
            );
        }
        return jdbcTemplate.query(
            "SELECT id, slug, display_name, usage_count FROM tags ORDER BY usage_count DESC, display_name LIMIT 100",
            (rs, rowNum) -> new TagDto(rs.getLong("id"), rs.getString("slug"), rs.getString("display_name"), rs.getInt("usage_count"))
        );
    }

    @GetMapping("/posts/{id}/related")
    public List<PostSummaryDto> getRelatedPosts(@PathVariable Long id, @AuthenticationPrincipal OidcUser user) {
        User appUser = access.requireCompleted(user.getSubject());
        Long userId = appUser.getId();
        var rows = jdbcTemplate.queryForList("SELECT subject_code, topic_id, professorship_id FROM posts WHERE id = ?", id);
        if (rows.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Publicación no encontrada");
        Map<String,Object> r = rows.get(0);
        String subjectCode = (String) r.get("subject_code");
        Long topicId = ((Number) r.get("topic_id")).longValue();
        Long professorshipId = r.get("professorship_id") != null ? ((Number) r.get("professorship_id")).longValue() : null;
        String baseFrom = "FROM posts p JOIN forum_subjects fs ON fs.code = p.subject_code LEFT JOIN professorships pr ON pr.id = p.professorship_id AND pr.subject_code = p.subject_code LEFT JOIN topics t ON t.id = p.topic_id AND t.subject_code = p.subject_code JOIN users u ON u.id = p.author_id LEFT JOIN personal_data pd ON pd.user_id = u.id";
        String sql = "SELECT p.id, p.type, p.title, SUBSTRING(p.body FROM 1 FOR 200) AS excerpt, p.outdated, p.created_at, p.subject_code, fs.name AS subject_name, p.professorship_id, pr.name AS professorship_name, p.topic_id, t.name AS topic_name, p.material_kind, u.id AS author_id, pd.first_name, pd.last_name, pd.avatar_url, (SELECT COUNT(*) FROM comments c WHERE c.post_id = p.id) AS comments_count, (SELECT COUNT(*) FROM content_ratings cr WHERE (cr.content_type = 'POST_QUESTION' OR cr.content_type = 'POST_MATERIAL') AND cr.content_id = p.id AND cr.vote_type = 'LIKE') AS likes_count, (SELECT COUNT(*) FROM content_ratings cr WHERE (cr.content_type = 'POST_QUESTION' OR cr.content_type = 'POST_MATERIAL') AND cr.content_id = p.id AND cr.vote_type = 'DISLIKE') AS dislikes_count, (SELECT cr.vote_type FROM content_ratings cr WHERE (cr.content_type = 'POST_QUESTION' OR cr.content_type = 'POST_MATERIAL') AND cr.content_id = p.id AND cr.user_id = ?) AS vote_by_me " + baseFrom + " WHERE p.subject_code = ? AND p.topic_id = ? AND p.type = 'MATERIAL' AND p.id <> ? ORDER BY CASE WHEN p.professorship_id IS NOT DISTINCT FROM ? THEN 1 WHEN p.professorship_id IS NULL THEN 2 ELSE 3 END, likes_count DESC, p.created_at DESC LIMIT 3";
        List<PostSummaryDto> items = jdbcTemplate.query(sql, ForumPostMapper::summary, userId, subjectCode, topicId, id, professorshipId);
        return items;
    }

    private ProfessorshipDto toProfessorshipDto(Professorship p, ForumSubject subject) {
        List<String> professors = professorshipProfessorRepository.findAll().stream()
                .filter(pp -> pp.getProfessorship().getId().equals(p.getId()))
                .map(pp -> pp.getProfessorName())
                .collect(Collectors.toList());
        int postsCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM posts WHERE subject_code = ? AND professorship_id = ?",
                Integer.class, subject.getCode(), p.getId());
        return new ProfessorshipDto(p.getId(), p.getName(), new SubjectDto(subject.getCode(), subject.getName()), professors, postsCount);
    }

    public record SubjectDto(String code, String name) {}
    public record TopicDto(Long id, String name) {}
    public record ProfessorshipDto(Long id, String name, SubjectDto subject, List<String> professors, int posts_count) {}
    public record ProfessorshipsResponse(List<ProfessorshipDto> mine, List<ProfessorshipDto> others) {}
    public record AuthorDto(Long id, String name, String avatar_url) {}
    public record LinkDto(Long id, String url) {}
    public record FileDto(Long id, String file_name, String file_path, String mime_type, long size_bytes) {}
    public record CommentDto(Long id, AuthorDto author, String body, java.time.OffsetDateTime created_at, boolean can_delete, int likes_count, int dislikes_count, String vote_by_me) {}
    public record PostSummaryDto(Long id, String type, String title, String excerpt, AuthorDto author, java.time.OffsetDateTime created_at, SubjectDto subject, ProfessorshipDto professorship, TopicDto topic, String material_kind, int comments_count, int likes_count, int dislikes_count, String vote_by_me, boolean outdated) {}
    public record PostDetailDto(Long id, String type, String title, String body, String excerpt, AuthorDto author, java.time.OffsetDateTime created_at, SubjectDto subject, ProfessorshipDto professorship, TopicDto topic, String material_kind, int comments_count, int likes_count, int dislikes_count, String vote_by_me, List<LinkDto> links, List<FileDto> files, boolean outdated, boolean can_mark_outdated) {}
    public record PageResponse<T>(List<T> items, int page, int size, int total_elements, int total_pages) {}
    public record CreateQuestionRequest(String subject_code, Long professorship_id, Long topic_id, String title, String body) {}
    public record CreateMaterialRequest(String subject_code, Long professorship_id, Long topic_id, String title, String body, String material_kind) {}
    public record CreatePostRequest(
            String subject_code,
            Long professorship_id,
            String title,
            String body,
            List<String> tags,
            List<String> links
    ) {}
    public record CreateCommentRequest(String body) {}
    public record PostRef(Long id, String title) {}
    public record NotificationDto(Long id, String type, AuthorDto actor, PostRef post, boolean read, java.time.OffsetDateTime created_at) {}
    public record UnreadCountDto(int count) {}
    public record VoteRequest(String vote) {}
    public record RatingResponse(int likes_count, int dislikes_count, String vote_by_me) {}
    public record TagDto(Long id, String slug, String display_name, int usage_count) {}
}