package ar.edu.uba.fiuba.connect.forum.api;

import ar.edu.uba.fiuba.connect.forum.domain.ForumSubject;
import ar.edu.uba.fiuba.connect.forum.domain.Professorship;
import ar.edu.uba.fiuba.connect.forum.domain.ProfessorshipProfessor;
import ar.edu.uba.fiuba.connect.forum.domain.Topic;
import ar.edu.uba.fiuba.connect.forum.infrastructure.ForumSubjectCodeRepository;
import ar.edu.uba.fiuba.connect.forum.infrastructure.ForumSubjectRepository;
import ar.edu.uba.fiuba.connect.forum.infrastructure.ProfessorshipProfessorRepository;
import ar.edu.uba.fiuba.connect.forum.infrastructure.ProfessorshipRepository;
import ar.edu.uba.fiuba.connect.forum.infrastructure.TopicRepository;
import ar.edu.uba.fiuba.connect.user.domain.User;
import ar.edu.uba.fiuba.connect.user.infrastructure.UserRepository;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import ar.edu.uba.fiuba.connect.user.api.ProfileDtos;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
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
    private final UserRepository userRepository;
    private final JdbcTemplate jdbcTemplate;

    public ForumController(ForumSubjectRepository forumSubjectRepository,
                           ForumSubjectCodeRepository forumSubjectCodeRepository,
                           ProfessorshipRepository professorshipRepository,
                           ProfessorshipProfessorRepository professorshipProfessorRepository,
                           TopicRepository topicRepository,
                           UserRepository userRepository,
                           JdbcTemplate jdbcTemplate) {
        this.forumSubjectRepository = forumSubjectRepository;
        this.forumSubjectCodeRepository = forumSubjectCodeRepository;
        this.professorshipRepository = professorshipRepository;
        this.professorshipProfessorRepository = professorshipProfessorRepository;
        this.topicRepository = topicRepository;
        this.userRepository = userRepository;
        this.jdbcTemplate = jdbcTemplate;
    }

    private void requireOnboarding(OidcUser user) {
        User appUser = userRepository.findByGoogleId(user.getSubject())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Usuario no encontrado"));
        if (!appUser.isOnboardingCompleted()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Onboarding incompleto");
        }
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
        requireOnboarding(user);
        User appUser = userRepository.findByGoogleId(user.getSubject())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Usuario no encontrado"));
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
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @AuthenticationPrincipal OidcUser user) {
        requireOnboarding(user);
        User appUser = userRepository.findByGoogleId(user.getSubject())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Usuario no encontrado"));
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
        String dataSql = "SELECT p.id, p.type, p.title, SUBSTRING(p.body FROM 1 FOR 200) AS excerpt, p.created_at, p.subject_code, fs.name AS subject_name, p.professorship_id, pr.name AS professorship_name, p.topic_id, t.name AS topic_name, p.material_kind, u.id AS author_id, pd.first_name, pd.last_name, pd.avatar_url, (SELECT COUNT(*) FROM comments c WHERE c.post_id = p.id) AS comments_count, (SELECT COUNT(*) FROM material_ratings mr WHERE mr.post_id = p.id AND mr.vote_type = 'LIKE') AS likes_count, (SELECT COUNT(*) FROM material_ratings mr WHERE mr.post_id = p.id AND mr.vote_type = 'DISLIKE') AS dislikes_count, (SELECT vote_type FROM material_ratings mr2 WHERE mr2.post_id = p.id AND mr2.user_id = ?) AS vote_by_me " + baseFrom + " " + where + " ORDER BY p.created_at DESC LIMIT ? OFFSET ?";
        List<Object> dataParams = new ArrayList<>();
        dataParams.add(userId);
        dataParams.addAll(params);
        dataParams.add(size);
        dataParams.add(page * size);
        List<PostSummaryDto> items = jdbcTemplate.query(dataSql, (rs, rowNum) -> {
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
            String authorName = (first != null && last != null && !first.isBlank() && !last.isBlank()) ? first + " " + last : "Estudiante";
            AuthorDto author = new AuthorDto(authorId, authorName, avatar);
            SubjectDto sub = new SubjectDto(subjCode, subjName);
            ProfessorshipDto profDto = profId != null ? new ProfessorshipDto(profId, profName, sub, List.of(), 0) : null;
            TopicDto topicDto = topicId != null ? new TopicDto(topicId, topicName) : null;
            int commentsCount = rs.getInt("comments_count");
            int likesCount = rs.getInt("likes_count");
            int dislikesCount = rs.getInt("dislikes_count");
            String voteByMe = rs.getString("vote_by_me");
            return new PostSummaryDto(id, typeVal, title, excerpt, author, createdAt, sub, profDto, topicDto, materialKind, commentsCount, likesCount, dislikesCount, voteByMe);
        }, dataParams.toArray());
        int totalPages = (int) Math.ceil((double) totalElements / size);
        return new PageResponse<>(items, page, size, totalElements, totalPages);
    }

    @GetMapping("/posts/{id}")
    @Operation(summary = "Obtener publicación por id")
    public PostDetailDto getPostById(@PathVariable Long id, @AuthenticationPrincipal OidcUser user) {
        requireOnboarding(user);
        User appUser = userRepository.findByGoogleId(user.getSubject())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Usuario no encontrado"));
        Long userId = appUser.getId();
        String sql = "SELECT p.id, p.type, p.title, p.body, p.created_at, p.subject_code, fs.name AS subject_name, p.professorship_id, pr.name AS professorship_name, p.topic_id, t.name AS topic_name, p.material_kind, u.id AS author_id, pd.first_name, pd.last_name, pd.avatar_url, (SELECT COUNT(*) FROM comments c WHERE c.post_id = p.id) AS comments_count, (SELECT COUNT(*) FROM material_ratings mr WHERE mr.post_id = p.id AND mr.vote_type = 'LIKE') AS likes_count, (SELECT COUNT(*) FROM material_ratings mr WHERE mr.post_id = p.id AND mr.vote_type = 'DISLIKE') AS dislikes_count, (SELECT vote_type FROM material_ratings mr2 WHERE mr2.post_id = p.id AND mr2.user_id = ?) AS vote_by_me FROM posts p JOIN forum_subjects fs ON fs.code = p.subject_code LEFT JOIN professorships pr ON pr.id = p.professorship_id AND pr.subject_code = p.subject_code LEFT JOIN topics t ON t.id = p.topic_id AND t.subject_code = p.subject_code JOIN users u ON u.id = p.author_id LEFT JOIN personal_data pd ON pd.user_id = u.id WHERE p.id = ?";
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(sql, userId, id);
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
        String authorName = (first != null && last != null && !first.isBlank() && !last.isBlank()) ? first + " " + last : "Estudiante";
        AuthorDto author = new AuthorDto(authorId, authorName, avatar);
        SubjectDto sub = new SubjectDto(subjCode, subjName);
        ProfessorshipDto profDto = profId != null ? new ProfessorshipDto(profId, profName, sub, List.of(), 0) : null;
        TopicDto topicDto = topicId != null ? new TopicDto(topicId, topicName) : null;
        int commentsCount = ((Number) r.get("comments_count")).intValue();
        int likesCount = ((Number) r.get("likes_count")).intValue();
        int dislikesCount = ((Number) r.get("dislikes_count")).intValue();
        String voteByMe = (String) r.get("vote_by_me");
        List<LinkDto> links = jdbcTemplate.query("SELECT id, url FROM post_links WHERE post_id = ?", (rs, rowNum) -> new LinkDto(rs.getLong("id"), rs.getString("url")), id);
        String excerpt = body != null && body.length() > 200 ? body.substring(0,200) : body;
        return new PostDetailDto(postId, typeVal, title, body, excerpt, author, createdAt, sub, profDto, topicDto, materialKind, commentsCount, likesCount, dislikesCount, voteByMe, links);
    }

    @GetMapping("/posts/{id}/comments")
    @Operation(summary = "Listar comentarios de una publicación")
    public List<CommentDto> getPostComments(@PathVariable Long id, @AuthenticationPrincipal OidcUser user) {
        requireOnboarding(user);
        User appUser = userRepository.findByGoogleId(user.getSubject())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Usuario no encontrado"));
        Long userId = appUser.getId();
        boolean exists = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM posts WHERE id = ?", Integer.class, id) > 0;
        if (!exists) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Publicación no encontrada");
        }
        String sql = "SELECT c.id, c.body, c.created_at, u.id AS author_id, pd.first_name, pd.last_name, pd.avatar_url, (SELECT COUNT(*) FROM comment_ratings cr WHERE cr.comment_id = c.id AND cr.vote_type = 'LIKE') AS likes_count, (SELECT COUNT(*) FROM comment_ratings cr WHERE cr.comment_id = c.id AND cr.vote_type = 'DISLIKE') AS dislikes_count, (SELECT vote_type FROM comment_ratings cr2 WHERE cr2.comment_id = c.id AND cr2.user_id = ?) AS vote_by_me FROM comments c JOIN users u ON u.id = c.author_id LEFT JOIN personal_data pd ON pd.user_id = u.id WHERE c.post_id = ? ORDER BY c.created_at ASC";
        return jdbcTemplate.query(sql, (rs, rowNum) -> {
            Long commentId = rs.getLong("id");
            String body = rs.getString("body");
            OffsetDateTime createdAt = rs.getTimestamp("created_at").toInstant().atOffset(ZoneOffset.UTC);
            Long authorId = rs.getLong("author_id");
            String first = rs.getString("first_name");
            String last = rs.getString("last_name");
            String avatar = rs.getString("avatar_url");
            String authorName = (first != null && last != null && !first.isBlank() && !last.isBlank()) ? first + " " + last : "Estudiante";
            AuthorDto author = new AuthorDto(authorId, authorName, avatar);
            boolean canDelete = authorId.equals(userId);
            return new CommentDto(commentId, author, body, createdAt, canDelete, rs.getInt("likes_count"), rs.getInt("dislikes_count"), rs.getString("vote_by_me"));
        }, userId, id);
    }

    @PostMapping("/posts/{id}/comments")
    @Transactional
    @Operation(summary = "Crear comentario")
    public ResponseEntity<?> createComment(@PathVariable Long id, @AuthenticationPrincipal OidcUser user, @RequestBody CreateCommentRequest req) {
        requireOnboarding(user);
        User appUser = userRepository.findByGoogleId(user.getSubject())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Usuario no encontrado"));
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

        if (!userId.equals(postAuthorId)) {
            jdbcTemplate.update("INSERT INTO notifications (user_id, type, actor_id, post_id, comment_id, created_at) VALUES (?, 'POST_COMMENTED', ?, ?, ?, now())",
                    postAuthorId, userId, id, commentId);
        }

        String authorSql = "SELECT u.id AS author_id, pd.first_name, pd.last_name, pd.avatar_url FROM users u LEFT JOIN personal_data pd ON pd.user_id = u.id WHERE u.id = ?";
        Map<String, Object> authorRow = jdbcTemplate.queryForMap(authorSql, userId);
        Long authorId = ((Number) authorRow.get("author_id")).longValue();
        String first = (String) authorRow.get("first_name");
        String last = (String) authorRow.get("last_name");
        String avatar = (String) authorRow.get("avatar_url");
        String authorName = (first != null && last != null && !first.isBlank() && !last.isBlank()) ? first + " " + last : "Estudiante";
        AuthorDto author = new AuthorDto(authorId, authorName, avatar);
        CommentDto dto = new CommentDto(commentId, author, body, createdAt, true, 0, 0, null);
        return ResponseEntity.status(HttpStatus.CREATED).body(dto);
    }

    @PutMapping("/comments/{commentId}/rating")
    @Transactional
    @Operation(summary = "Votar una respuesta")
    public RatingResponse rateComment(@PathVariable Long commentId, @AuthenticationPrincipal OidcUser user, @RequestBody VoteRequest req) {
        requireOnboarding(user);
        User appUser = userRepository.findByGoogleId(user.getSubject())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Usuario no encontrado"));
        Long userId = appUser.getId();
        String vote = req.vote();
        if (!"LIKE".equals(vote) && !"DISLIKE".equals(vote)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "El voto debe ser LIKE o DISLIKE");
        }
        Long authorId = jdbcTemplate.queryForObject("SELECT author_id FROM comments WHERE id = ?", Long.class, commentId);
        if (authorId == null) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Respuesta no encontrada");
        jdbcTemplate.update("INSERT INTO comment_ratings (comment_id, user_id, vote_type) VALUES (?, ?, ?) ON CONFLICT (comment_id, user_id) DO UPDATE SET vote_type = EXCLUDED.vote_type", commentId, userId, vote);
        return commentRatingResponse(commentId, userId);
    }

    @DeleteMapping("/comments/{commentId}/rating")
    @Transactional
    public RatingResponse removeCommentRating(@PathVariable Long commentId, @AuthenticationPrincipal OidcUser user) {
        requireOnboarding(user);
        User appUser = userRepository.findByGoogleId(user.getSubject())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Usuario no encontrado"));
        Long userId = appUser.getId();
        if (jdbcTemplate.queryForObject("SELECT COUNT(*) FROM comments WHERE id = ?", Integer.class, commentId) == 0) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Respuesta no encontrada");
        }
        jdbcTemplate.update("DELETE FROM comment_ratings WHERE comment_id = ? AND user_id = ?", commentId, userId);
        return commentRatingResponse(commentId, userId);
    }

    private RatingResponse commentRatingResponse(Long commentId, Long userId) {
        Map<String, Object> counts = jdbcTemplate.queryForMap("SELECT COUNT(*) FILTER (WHERE vote_type = 'LIKE') AS likes_count, COUNT(*) FILTER (WHERE vote_type = 'DISLIKE') AS dislikes_count FROM comment_ratings WHERE comment_id = ?", commentId);
        List<String> votes = jdbcTemplate.queryForList("SELECT vote_type FROM comment_ratings WHERE comment_id = ? AND user_id = ?", String.class, commentId, userId);
        String voteByMe = votes.isEmpty() ? null : votes.get(0);
        return new RatingResponse(((Number) counts.get("likes_count")).intValue(), ((Number) counts.get("dislikes_count")).intValue(), voteByMe);
    }

    @DeleteMapping("/posts/{id}/comments/{commentId}")
    @Operation(summary = "Eliminar comentario")
    public ResponseEntity<Void> deleteComment(@PathVariable Long id, @PathVariable Long commentId, @AuthenticationPrincipal OidcUser user) {
        requireOnboarding(user);
        User appUser = userRepository.findByGoogleId(user.getSubject())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Usuario no encontrado"));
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
        requireOnboarding(user);
        User appUser = userRepository.findByGoogleId(user.getSubject()).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Usuario no encontrado"));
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
            if (b.length() > 4000) errors.add(new ProfileDtos.ValidationError("body", "El cuerpo no puede superar 4000 caracteres"));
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
        String detailSql = "SELECT p.id, p.type, p.title, p.body, p.created_at, p.subject_code, fs.name AS subject_name, p.professorship_id, pr.name AS professorship_name, p.topic_id, t.name AS topic_name, p.material_kind, u.id AS author_id, pd.first_name, pd.last_name, pd.avatar_url, (SELECT COUNT(*) FROM comments c WHERE c.post_id = p.id) AS comments_count, (SELECT COUNT(*) FROM material_ratings mr WHERE mr.post_id = p.id AND mr.vote_type = 'LIKE') AS likes_count, (SELECT COUNT(*) FROM material_ratings mr WHERE mr.post_id = p.id AND mr.vote_type = 'DISLIKE') AS dislikes_count, (SELECT vote_type FROM material_ratings mr2 WHERE mr2.post_id = p.id AND mr2.user_id = ?) AS vote_by_me FROM posts p JOIN forum_subjects fs ON fs.code = p.subject_code LEFT JOIN professorships pr ON pr.id = p.professorship_id AND pr.subject_code = p.subject_code LEFT JOIN topics t ON t.id = p.topic_id AND t.subject_code = p.subject_code JOIN users u ON u.id = p.author_id LEFT JOIN personal_data pd ON pd.user_id = u.id WHERE p.id = ?";
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(detailSql, userId, postId);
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
        String authorName = (first != null && last != null && !first.isBlank() && !last.isBlank()) ? first + " " + last : "Estudiante";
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
        PostDetailDto dto = new PostDetailDto(id, typeVal, tTitle, tBody, excerpt, author, createdAt, sub, profDto, topicDto, materialKind, commentsCount, likesCount, dislikesCount, voteByMe, links);
        return ResponseEntity.status(HttpStatus.CREATED).body(dto);
    }

    @PostMapping("/posts/materials")
    @Transactional
    @Operation(summary = "Crear material")
    public ResponseEntity<?> createMaterial(@AuthenticationPrincipal OidcUser user, @RequestBody CreateMaterialRequest req) {
        requireOnboarding(user);
        User appUser = userRepository.findByGoogleId(user.getSubject()).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Usuario no encontrado"));
        Long userId = appUser.getId();
        List<ProfileDtos.ValidationError> errors = new ArrayList<>();
        String subjectCode = req.subject_code();
        Long professorshipId = req.professorship_id();
        Long topicId = req.topic_id();
        String title = req.title();
        String body = req.body();
        String materialKind = req.material_kind();
        List<String> links = req.links();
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
            if (b.length() > 4000) errors.add(new ProfileDtos.ValidationError("body", "El cuerpo no puede superar 4000 caracteres"));
        }
        if (materialKind == null || materialKind.isBlank()) errors.add(new ProfileDtos.ValidationError("material_kind", "La clasificación es obligatoria"));
        else {
            if (!materialKind.equals("APUNTE") && !materialKind.equals("EJERCICIO_RESUELTO") && !materialKind.equals("RESUMEN") && !materialKind.equals("EXAMEN_RESUELTO") && !materialKind.equals("OTRO")) {
                errors.add(new ProfileDtos.ValidationError("material_kind", "La clasificación es inválida"));
            }
        }
        if (links == null || links.isEmpty()) errors.add(new ProfileDtos.ValidationError("links", "Los links son obligatorios"));
        else {
            if (links.size() < 1 || links.size() > 5) errors.add(new ProfileDtos.ValidationError("links", "Debe haber al menos 1 link y máximo 5"));
            Set<String> seen = new HashSet<>();
            for (String url : links) {
                if (url == null || url.isBlank()) {
                    errors.add(new ProfileDtos.ValidationError("links", "El link no puede estar vacío"));
                    continue;
                }
                String u = url.trim();
                if (u.length() > 2048) errors.add(new ProfileDtos.ValidationError("links", "El link no puede superar 2048 caracteres"));
                if (!seen.add(u)) errors.add(new ProfileDtos.ValidationError("links", "No se permiten links repetidos"));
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
        for (String url : links) {
            jdbcTemplate.update("INSERT INTO post_links (post_id, url, created_at) VALUES (?, ?, now())", postId, url.trim());
        }
        String detailSql = "SELECT p.id, p.type, p.title, p.body, p.created_at, p.subject_code, fs.name AS subject_name, p.professorship_id, pr.name AS professorship_name, p.topic_id, t.name AS topic_name, p.material_kind, u.id AS author_id, pd.first_name, pd.last_name, pd.avatar_url, (SELECT COUNT(*) FROM comments c WHERE c.post_id = p.id) AS comments_count, (SELECT COUNT(*) FROM material_ratings mr WHERE mr.post_id = p.id AND mr.vote_type = 'LIKE') AS likes_count, (SELECT COUNT(*) FROM material_ratings mr WHERE mr.post_id = p.id AND mr.vote_type = 'DISLIKE') AS dislikes_count, (SELECT vote_type FROM material_ratings mr2 WHERE mr2.post_id = p.id AND mr2.user_id = ?) AS vote_by_me FROM posts p JOIN forum_subjects fs ON fs.code = p.subject_code LEFT JOIN professorships pr ON pr.id = p.professorship_id AND pr.subject_code = p.subject_code LEFT JOIN topics t ON t.id = p.topic_id AND t.subject_code = p.subject_code JOIN users u ON u.id = p.author_id LEFT JOIN personal_data pd ON pd.user_id = u.id WHERE p.id = ?";
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(detailSql, userId, postId);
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
        String authorName = (first != null && last != null && !first.isBlank() && !last.isBlank()) ? first + " " + last : "Estudiante";
        AuthorDto author = new AuthorDto(authorId, authorName, avatar);
        SubjectDto sub = new SubjectDto(subjCode, subjName);
        ProfessorshipDto profDto = profId != null ? new ProfessorshipDto(profId, profName, sub, List.of(), 0) : null;
        TopicDto topicDto = topId != null ? new TopicDto(topId, topName) : null;
        int commentsCount = ((Number) r.get("comments_count")).intValue();
        int likesCount = ((Number) r.get("likes_count")).intValue();
        int dislikesCount = ((Number) r.get("dislikes_count")).intValue();
        String voteByMe = (String) r.get("vote_by_me");
        List<LinkDto> linkDtos = jdbcTemplate.query("SELECT id, url FROM post_links WHERE post_id = ?", (rs, rowNum) -> new LinkDto(rs.getLong("id"), rs.getString("url")), postId);
        String excerpt = tBody != null && tBody.length() > 200 ? tBody.substring(0,200) : tBody;
        PostDetailDto dto = new PostDetailDto(id, typeVal, tTitle, tBody, excerpt, author, createdAt, sub, profDto, topicDto, matKind, commentsCount, likesCount, dislikesCount, voteByMe, linkDtos);
        return ResponseEntity.status(HttpStatus.CREATED).body(dto);
    }

    @GetMapping("/notifications")
    public PageResponse<NotificationDto> getNotifications(@AuthenticationPrincipal OidcUser user, @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        requireOnboarding(user);
        User appUser = userRepository.findByGoogleId(user.getSubject())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Usuario no encontrado"));
        Long userId = appUser.getId();
        if (size <= 0 || size > 50) size = 20;
        if (page < 0) page = 0;
        int totalElements = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM notifications WHERE user_id = ?", Integer.class, userId);
        String sql = "SELECT n.id, n.type, n.created_at, n.read_at, n.actor_id, u.id AS actor_user_id, pd.first_name, pd.last_name, pd.avatar_url, p.id AS post_id, p.title FROM notifications n JOIN users u ON u.id = n.actor_id LEFT JOIN personal_data pd ON pd.user_id = u.id JOIN posts p ON p.id = n.post_id WHERE n.user_id = ? ORDER BY n.created_at DESC LIMIT ? OFFSET ?";
        List<NotificationDto> items = jdbcTemplate.query(sql, (rs, rowNum) -> {
            Long id = rs.getLong("id");
            String type = rs.getString("type");
            java.time.OffsetDateTime createdAt = rs.getTimestamp("created_at").toInstant().atOffset(java.time.ZoneOffset.UTC);
            java.sql.Timestamp readTs = rs.getTimestamp("read_at");
            boolean read = readTs != null;
            Long actorId = rs.getLong("actor_user_id");
            String first = rs.getString("first_name");
            String last = rs.getString("last_name");
            String avatar = rs.getString("avatar_url");
            String authorName = (first != null && last != null && !first.isBlank() && !last.isBlank()) ? first + " " + last : "Estudiante";
            AuthorDto actor = new AuthorDto(actorId, authorName, avatar);
            Long postId = rs.getLong("post_id");
            String postTitle = rs.getString("title");
            PostRef post = new PostRef(postId, postTitle);
            return new NotificationDto(id, type, actor, post, read, createdAt);
        }, userId, size, page * size);
        int totalPages = (int) Math.ceil((double) totalElements / size);
        return new PageResponse<>(items, page, size, totalElements, totalPages);
    }

    @GetMapping("/notifications/unread-count")
    public UnreadCountDto getUnreadCount(@AuthenticationPrincipal OidcUser user) {
        requireOnboarding(user);
        User appUser = userRepository.findByGoogleId(user.getSubject())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Usuario no encontrado"));
        Long userId = appUser.getId();
        int count = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM notifications WHERE user_id = ? AND read_at IS NULL", Integer.class, userId);
        return new UnreadCountDto(count);
    }

    @PatchMapping("/notifications/{id}")
    public ResponseEntity<Void> markNotificationRead(@PathVariable Long id, @AuthenticationPrincipal OidcUser user) {
        requireOnboarding(user);
        User appUser = userRepository.findByGoogleId(user.getSubject())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Usuario no encontrado"));
        Long userId = appUser.getId();
        List<Long> owners = jdbcTemplate.queryForList("SELECT user_id FROM notifications WHERE id = ?", Long.class, id);
        if (owners.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Notificación no encontrada");
        }
        Long owner = owners.get(0);
        if (!owner.equals(userId)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "No autorizado");
        }
        jdbcTemplate.update("UPDATE notifications SET read_at = COALESCE(read_at, now()) WHERE id = ?", id);
        return ResponseEntity.ok().build();
    }

    @PutMapping("/posts/{id}/rating")
    public RatingResponse ratePost(@PathVariable Long id, @RequestBody VoteRequest request, @AuthenticationPrincipal OidcUser user) {
        requireOnboarding(user);
        User appUser = userRepository.findByGoogleId(user.getSubject()).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Usuario no encontrado"));
        Long userId = appUser.getId();
        List<Map<String,Object>> rows = jdbcTemplate.queryForList("SELECT type, author_id FROM posts WHERE id = ?", id);
        if (rows.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Publicación no encontrada");
        Map<String,Object> r = rows.get(0);
        Long authorId = ((Number) r.get("author_id")).longValue();
        if (!"LIKE".equals(request.vote()) && !"DISLIKE".equals(request.vote())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "vote inválido");
        }
        jdbcTemplate.update("INSERT INTO material_ratings (post_id, user_id, vote_type, created_at) VALUES (?, ?, ?, now()) ON CONFLICT (post_id, user_id) DO UPDATE SET vote_type = EXCLUDED.vote_type", id, userId, request.vote());
        return voteCounts(id, request.vote());
    }

    @DeleteMapping("/posts/{id}/rating")
    public RatingResponse unratePost(@PathVariable Long id, @AuthenticationPrincipal OidcUser user) {
        requireOnboarding(user);
        User appUser = userRepository.findByGoogleId(user.getSubject()).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Usuario no encontrado"));
        Long userId = appUser.getId();
        Integer exists = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM posts WHERE id = ?", Integer.class, id);
        if (exists == null || exists == 0) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Publicación no encontrada");
        jdbcTemplate.update("DELETE FROM material_ratings WHERE post_id = ? AND user_id = ?", id, userId);
        return voteCounts(id, null);
    }

    private RatingResponse voteCounts(Long postId, String voteByMe) {
        Map<String, Object> counts = jdbcTemplate.queryForMap("SELECT COUNT(*) FILTER (WHERE vote_type = 'LIKE') AS likes_count, COUNT(*) FILTER (WHERE vote_type = 'DISLIKE') AS dislikes_count FROM material_ratings WHERE post_id = ?", postId);
        return new RatingResponse(((Number) counts.get("likes_count")).intValue(), ((Number) counts.get("dislikes_count")).intValue(), voteByMe);
    }

    @GetMapping("/posts/{id}/related")
    public List<PostSummaryDto> getRelatedPosts(@PathVariable Long id, @AuthenticationPrincipal OidcUser user) {
        requireOnboarding(user);
        User appUser = userRepository.findByGoogleId(user.getSubject()).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Usuario no encontrado"));
        Long userId = appUser.getId();
        List<Map<String,Object>> rows = jdbcTemplate.queryForList("SELECT subject_code, topic_id, professorship_id FROM posts WHERE id = ?", id);
        if (rows.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Publicación no encontrada");
        Map<String,Object> r = rows.get(0);
        String subjectCode = (String) r.get("subject_code");
        Long topicId = ((Number) r.get("topic_id")).longValue();
        Long professorshipId = r.get("professorship_id") != null ? ((Number) r.get("professorship_id")).longValue() : null;
        String baseFrom = "FROM posts p JOIN forum_subjects fs ON fs.code = p.subject_code LEFT JOIN professorships pr ON pr.id = p.professorship_id AND pr.subject_code = p.subject_code LEFT JOIN topics t ON t.id = p.topic_id AND t.subject_code = p.subject_code JOIN users u ON u.id = p.author_id LEFT JOIN personal_data pd ON pd.user_id = u.id";
        String sql = "SELECT p.id, p.type, p.title, SUBSTRING(p.body FROM 1 FOR 200) AS excerpt, p.created_at, p.subject_code, fs.name AS subject_name, p.professorship_id, pr.name AS professorship_name, p.topic_id, t.name AS topic_name, p.material_kind, u.id AS author_id, pd.first_name, pd.last_name, pd.avatar_url, (SELECT COUNT(*) FROM comments c WHERE c.post_id = p.id) AS comments_count, (SELECT COUNT(*) FROM material_ratings mr WHERE mr.post_id = p.id AND mr.vote_type = 'LIKE') AS likes_count, (SELECT COUNT(*) FROM material_ratings mr WHERE mr.post_id = p.id AND mr.vote_type = 'DISLIKE') AS dislikes_count, (SELECT vote_type FROM material_ratings mr2 WHERE mr2.post_id = p.id AND mr2.user_id = ?) AS vote_by_me " + baseFrom + " WHERE p.subject_code = ? AND p.topic_id = ? AND p.type = 'MATERIAL' AND p.id <> ? ORDER BY CASE WHEN p.professorship_id IS NOT DISTINCT FROM ? THEN 1 WHEN p.professorship_id IS NULL THEN 2 ELSE 3 END, likes_count DESC, p.created_at DESC LIMIT 3";
        List<PostSummaryDto> items = jdbcTemplate.query(sql, (rs, rowNum) -> {
            Long postId = rs.getLong("id");
            String typeVal = rs.getString("type");
            String title = rs.getString("title");
            String excerpt = rs.getString("excerpt");
            OffsetDateTime createdAt = rs.getTimestamp("created_at").toInstant().atOffset(ZoneOffset.UTC);
            String subjCode = rs.getString("subject_code");
            String subjName = rs.getString("subject_name");
            Long profId = rs.getObject("professorship_id") != null ? rs.getLong("professorship_id") : null;
            String profName = rs.getString("professorship_name");
            Long topId = rs.getObject("topic_id") != null ? rs.getLong("topic_id") : null;
            String topName = rs.getString("topic_name");
            String materialKind = rs.getString("material_kind");
            Long authorId = rs.getLong("author_id");
            String first = rs.getString("first_name");
            String last = rs.getString("last_name");
            String avatar = rs.getString("avatar_url");
            String authorName = (first != null && last != null && !first.isBlank() && !last.isBlank()) ? first + " " + last : "Estudiante";
            AuthorDto author = new AuthorDto(authorId, authorName, avatar);
            SubjectDto sub = new SubjectDto(subjCode, subjName);
            ProfessorshipDto profDto = profId != null ? new ProfessorshipDto(profId, profName, sub, List.of(), 0) : null;
            TopicDto topicDto = topId != null ? new TopicDto(topId, topName) : null;
            int commentsCount = rs.getInt("comments_count");
            int likesCount = rs.getInt("likes_count");
            int dislikesCount = rs.getInt("dislikes_count");
            String voteByMe = rs.getString("vote_by_me");
            return new PostSummaryDto(postId, typeVal, title, excerpt, author, createdAt, sub, profDto, topicDto, materialKind, commentsCount, likesCount, dislikesCount, voteByMe);
        }, userId, subjectCode, topicId, id, professorshipId);
        return items;
    }

    private ProfessorshipDto toProfessorshipDto(Professorship p, ForumSubject subject) {
        List<String> professors = professorshipProfessorRepository.findAll().stream()
                .filter(pp -> pp.getProfessorship().getId().equals(p.getId()))
                .map(pp -> pp.getProfessorName())
                .collect(Collectors.toList());
        return new ProfessorshipDto(p.getId(), p.getName(), new SubjectDto(subject.getCode(), subject.getName()), professors, 0);
    }

    public record SubjectDto(String code, String name) {}
    public record TopicDto(Long id, String name) {}
    public record ProfessorshipDto(Long id, String name, SubjectDto subject, List<String> professors, int posts_count) {}
    public record ProfessorshipsResponse(List<ProfessorshipDto> mine, List<ProfessorshipDto> others) {}
    public record AuthorDto(Long id, String name, String avatar_url) {}
    public record LinkDto(Long id, String url) {}
    public record CommentDto(Long id, AuthorDto author, String body, java.time.OffsetDateTime created_at, boolean can_delete, int likes_count, int dislikes_count, String vote_by_me) {}
    public record PostSummaryDto(Long id, String type, String title, String excerpt, AuthorDto author, java.time.OffsetDateTime created_at, SubjectDto subject, ProfessorshipDto professorship, TopicDto topic, String material_kind, int comments_count, int likes_count, int dislikes_count, String vote_by_me) {}
    public record PostDetailDto(Long id, String type, String title, String body, String excerpt, AuthorDto author, java.time.OffsetDateTime created_at, SubjectDto subject, ProfessorshipDto professorship, TopicDto topic, String material_kind, int comments_count, int likes_count, int dislikes_count, String vote_by_me, List<LinkDto> links) {}
    public record PageResponse<T>(List<T> items, int page, int size, int total_elements, int total_pages) {}
    public record CreateQuestionRequest(String subject_code, Long professorship_id, Long topic_id, String title, String body) {}
    public record CreateMaterialRequest(String subject_code, Long professorship_id, Long topic_id, String title, String body, String material_kind, List<String> links) {}
    public record CreateCommentRequest(String body) {}
    public record PostRef(Long id, String title) {}
    public record NotificationDto(Long id, String type, AuthorDto actor, PostRef post, boolean read, java.time.OffsetDateTime created_at) {}
    public record UnreadCountDto(int count) {}
    public record VoteRequest(String vote) {}
    public record RatingResponse(int likes_count, int dislikes_count, String vote_by_me) {}
}
