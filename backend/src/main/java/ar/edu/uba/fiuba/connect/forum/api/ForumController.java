package ar.edu.uba.fiuba.connect.forum.api;

import ar.edu.uba.fiuba.connect.forum.application.ForumAccessService;
import ar.edu.uba.fiuba.connect.forum.application.ForumGraphFeedService;
import ar.edu.uba.fiuba.connect.forum.application.ForumGraphFeedService.FeedResponse;
import ar.edu.uba.fiuba.connect.forum.application.ForumGraphFeedService.FeedSort;
import ar.edu.uba.fiuba.connect.forum.application.ForumPostService;
import ar.edu.uba.fiuba.connect.forum.application.ForumPostService.ListCriteria;
import ar.edu.uba.fiuba.connect.forum.application.ForumPostService.NewPost;
import ar.edu.uba.fiuba.connect.forum.application.ForumSearchService.Sort;
import ar.edu.uba.fiuba.connect.forum.domain.ForumSubject;
import ar.edu.uba.fiuba.connect.forum.domain.Professorship;
import ar.edu.uba.fiuba.connect.forum.infrastructure.ForumSubjectRepository;
import ar.edu.uba.fiuba.connect.forum.infrastructure.ProfessorshipProfessorRepository;
import ar.edu.uba.fiuba.connect.forum.infrastructure.ProfessorshipRepository;
import ar.edu.uba.fiuba.connect.forum.infrastructure.TopicRepository;
import ar.edu.uba.fiuba.connect.user.api.ProfileDtos;
import ar.edu.uba.fiuba.connect.user.domain.User;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * API HTTP de los foros. Solo valida la entrada y delega: la lógica vive en
 * {@link ForumPostService} (publicaciones) y {@link ForumGraphFeedService} (feed personalizado).
 */
@RestController
@RequestMapping("/forums")
@Tag(name = "Foros", description = "Catálogos de foros académicos")
public class ForumController {

    static final int MAX_TITLE = 200;
    static final int MAX_BODY = 4000;
    static final int MAX_COMMENT = 4000;

    private final ForumSubjectRepository forumSubjectRepository;
    private final ProfessorshipRepository professorshipRepository;
    private final ProfessorshipProfessorRepository professorshipProfessorRepository;
    private final TopicRepository topicRepository;
    private final ForumAccessService access;
    private final ForumPostService posts;
    private final ForumGraphFeedService feed;

    public ForumController(ForumSubjectRepository forumSubjectRepository,
                           ProfessorshipRepository professorshipRepository,
                           ProfessorshipProfessorRepository professorshipProfessorRepository,
                           TopicRepository topicRepository,
                           ForumAccessService access,
                           ForumPostService posts,
                           ForumGraphFeedService feed) {
        this.forumSubjectRepository = forumSubjectRepository;
        this.professorshipRepository = professorshipRepository;
        this.professorshipProfessorRepository = professorshipProfessorRepository;
        this.topicRepository = topicRepository;
        this.access = access;
        this.posts = posts;
        this.feed = feed;
    }

    // ------------------------------------------------------------------ catálogo

    @GetMapping("/subjects")
    @Operation(summary = "Listar materias de foro")
    @ApiResponse(responseCode = "200", description = "Catálogo de materias del foro")
    public List<SubjectDto> getSubjects(@AuthenticationPrincipal OidcUser user) {
        access.requireCompleted(user.getSubject());
        return forumSubjectRepository.findAll().stream()
                .map(s -> new SubjectDto(s.getCode(), s.getName()))
                .toList();
    }

    @GetMapping("/subjects/{code}/professorships")
    @Operation(summary = "Cátedras de una materia")
    @ApiResponse(responseCode = "404", description = "Materia inexistente")
    public List<ProfessorshipDto> getProfessorshipsBySubject(@PathVariable String code, @AuthenticationPrincipal OidcUser user) {
        access.requireCompleted(user.getSubject());
        ForumSubject subject = requireSubject(code);
        return toProfessorshipDtos(professorshipRepository.findBySubjectCodeOrderByNameAsc(code), Map.of(code, subject));
    }

    @GetMapping("/subjects/{code}/topics")
    @Operation(summary = "Temas de una materia")
    @ApiResponse(responseCode = "404", description = "Materia inexistente")
    public List<TopicDto> getTopicsBySubject(@PathVariable String code, @AuthenticationPrincipal OidcUser user) {
        access.requireCompleted(user.getSubject());
        requireSubject(code);
        return topicRepository.findBySubjectCodeOrderByPositionAsc(code).stream()
                .map(t -> new TopicDto(t.getId(), t.getName()))
                .toList();
    }

    @GetMapping("/professorships")
    @Operation(summary = "Listado de cátedras separado en las que curso (mine) y el resto (others)")
    public ProfessorshipsResponse getProfessorships(@AuthenticationPrincipal OidcUser user) {
        User appUser = access.requireCompleted(user.getSubject());
        Set<String> mineSubjects = posts.forumSubjectsInProgress(appUser.getId());
        Map<String, ForumSubject> subjects = forumSubjectRepository.findAll().stream()
                .collect(Collectors.toMap(ForumSubject::getCode, Function.identity()));
        List<ProfessorshipDto> all = toProfessorshipDtos(professorshipRepository.findAll(), subjects);
        Map<Boolean, List<ProfessorshipDto>> split = all.stream()
                .collect(Collectors.partitioningBy(p -> mineSubjects.contains(p.subject().code())));
        return new ProfessorshipsResponse(split.get(true), split.get(false));
    }

    @GetMapping("/tags")
    @Operation(summary = "Autocompletar tags o listar los más usados (globales o de una materia)")
    public List<TagDto> getTags(@RequestParam(required = false) String q,
                                @RequestParam(required = false) String subject_code,
                                @RequestParam(defaultValue = "20") int limit,
                                @AuthenticationPrincipal OidcUser user) {
        access.requireCompleted(user.getSubject());
        return posts.tags(q, subject_code, limit);
    }

    // ------------------------------------------------------------------ feed

    @GetMapping("/feed")
    @Operation(summary = "Feed personalizado \"Para vos\" basado en el grafo de conocimiento")
    public FeedResponse getFeed(@RequestParam(defaultValue = "0") int page,
                                @RequestParam(defaultValue = "10") int size,
                                @RequestParam(defaultValue = "RELEVANT") FeedSort sort,
                                @AuthenticationPrincipal OidcUser user) {
        User appUser = access.requireCompleted(user.getSubject());
        return feed.feed(appUser.getId(), page, size, sort);
    }

    // ------------------------------------------------------------------ publicaciones

    @GetMapping("/posts")
    @Operation(summary = "Listar publicaciones de una materia con filtros")
    public PageResponse<PostSummaryDto> getPosts(
            @RequestParam String subject_code,
            @RequestParam(required = false) Long professorship_id,
            @RequestParam(required = false) Long topic_id,
            @RequestParam(required = false) String type,
            @RequestParam(required = false) String tag,
            @RequestParam(defaultValue = "NEWEST") Sort sort,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size,
            @AuthenticationPrincipal OidcUser user) {
        User appUser = access.requireCompleted(user.getSubject());
        if (subject_code == null || subject_code.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "subject_code es obligatorio");
        }
        return posts.list(new ListCriteria(subject_code, professorship_id, topic_id, type, tag, sort, page, size), appUser.getId());
    }

    @GetMapping("/posts/unanswered-followed")
    @Operation(summary = "Consultas sin respuesta en materias o cátedras seguidas")
    public PageResponse<PostSummaryDto> getUnansweredFollowed(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "4") int size,
            @AuthenticationPrincipal OidcUser user) {
        User appUser = access.requireCompleted(user.getSubject());
        return posts.unansweredFollowed(appUser.getId(), page, size);
    }

    @PostMapping("/posts")
    @Operation(summary = "Crear publicación con tags arbitrarios (estilo #hashtag) y links opcionales")
    public ResponseEntity<?> createPost(@AuthenticationPrincipal OidcUser user, @RequestBody CreatePostRequest req) {
        User appUser = access.requireCompleted(user.getSubject());
        List<String> tags = req.tags() == null ? List.of() : req.tags();
        List<String> links = req.links() == null ? List.of() : req.links();

        List<ProfileDtos.ValidationError> errors = new ArrayList<>();
        if (req.subject_code() == null || req.subject_code().isBlank()) {
            errors.add(new ProfileDtos.ValidationError("subject_code", "El código de materia es obligatorio"));
        }
        validateText(errors, "title", "El título", req.title(), MAX_TITLE);
        validateText(errors, "body", "El cuerpo", req.body(), MAX_BODY);
        if (tags.size() > ForumPostService.MAX_TAGS) {
            errors.add(new ProfileDtos.ValidationError("tags", "Máximo " + ForumPostService.MAX_TAGS + " tags por publicación"));
        }
        if (links.size() > ForumPostService.MAX_LINKS) {
            errors.add(new ProfileDtos.ValidationError("links", "Máximo " + ForumPostService.MAX_LINKS + " links por publicación"));
        }
        if (!errors.isEmpty()) {
            return ResponseEntity.badRequest().body(new ProfileDtos.ValidationErrors(errors));
        }
        Long postId = posts.create(appUser, new NewPost(req.subject_code(), req.professorship_id(), req.title(), req.body(), tags, links));
        return ResponseEntity.status(HttpStatus.CREATED).body(Map.of("id", postId));
    }

    @GetMapping("/posts/{id}")
    @Operation(summary = "Obtener publicación por id")
    public PostDetailDto getPostById(@PathVariable Long id, @AuthenticationPrincipal OidcUser user) {
        User appUser = access.requireCompleted(user.getSubject());
        return posts.detail(id, appUser.getId());
    }

    public record OutdatedRequest(Boolean outdated) {}

    @PatchMapping("/posts/{id}/outdated")
    @Operation(summary = "Marcar o desmarcar una publicación propia como desactualizada")
    public ResponseEntity<Void> setOutdated(@PathVariable Long id, @RequestBody OutdatedRequest request,
                                            @AuthenticationPrincipal OidcUser user) {
        User appUser = access.requireCompleted(user.getSubject());
        if (request.outdated() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "outdated es obligatorio");
        }
        posts.setOutdated(id, appUser, request.outdated());
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/posts/{postId}/files")
    @Operation(summary = "Subir archivo adjunto a una publicación")
    public ResponseEntity<FileDto> uploadPostFile(@PathVariable Long postId, @RequestParam("file") MultipartFile file,
                                                  @AuthenticationPrincipal OidcUser user) {
        User appUser = access.requireCompleted(user.getSubject());
        return ResponseEntity.status(HttpStatus.CREATED).body(posts.attachFile(postId, appUser, file));
    }

    @DeleteMapping("/posts/{postId}/files/{fileId}")
    @Operation(summary = "Eliminar archivo adjunto de una publicación")
    public ResponseEntity<Void> deletePostFile(@PathVariable Long postId, @PathVariable Long fileId,
                                               @AuthenticationPrincipal OidcUser user) {
        User appUser = access.requireCompleted(user.getSubject());
        posts.deleteFile(postId, fileId, appUser);
        return ResponseEntity.noContent().build();
    }

    // ------------------------------------------------------------------ comentarios

    @GetMapping("/posts/{id}/comments")
    @Operation(summary = "Listar comentarios/respuestas directas con paginación por relevancia")
    public PageResponse<CommentDto> getPostComments(@PathVariable Long id,
                                                    @RequestParam(defaultValue = "0") int page,
                                                    @RequestParam(defaultValue = "10") int size,
                                                    @AuthenticationPrincipal OidcUser user) {
        User appUser = access.requireCompleted(user.getSubject());
        return posts.comments(id, appUser.getId(), page, size);
    }

    @GetMapping("/posts/{commentId}/replies")
    @Operation(summary = "Listar el subárbol de un comentario en orden de creación y jerarquía")
    public PageResponse<CommentDto> getCommentReplies(@PathVariable Long commentId,
                                                      @RequestParam(defaultValue = "0") int page,
                                                      @RequestParam(defaultValue = "10") int size,
                                                      @AuthenticationPrincipal OidcUser user) {
        User appUser = access.requireCompleted(user.getSubject());
        return posts.commentReplies(commentId, appUser.getId(), page, size);
    }

    @PostMapping("/posts/{rootId}/comments/{commentId}/accept")
    @Operation(summary = "Marcar una respuesta directa como aceptada (solo autor de la publicación)")
    public ResponseEntity<Void> acceptComment(@PathVariable Long rootId, @PathVariable Long commentId,
                                              @AuthenticationPrincipal OidcUser user) {
        User appUser = access.requireCompleted(user.getSubject());
        posts.setAccepted(rootId, commentId, appUser, true);
        return ResponseEntity.noContent().build();
    }

    @DeleteMapping("/posts/{rootId}/comments/{commentId}/accept")
    @Operation(summary = "Quitar la marca de respuesta aceptada")
    public ResponseEntity<Void> unacceptComment(@PathVariable Long rootId, @PathVariable Long commentId,
                                                @AuthenticationPrincipal OidcUser user) {
        User appUser = access.requireCompleted(user.getSubject());
        posts.setAccepted(rootId, commentId, appUser, false);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/posts/{id}/comments")
    @Operation(summary = "Crear comentario")
    public ResponseEntity<?> createComment(@PathVariable Long id, @AuthenticationPrincipal OidcUser user,
                                           @RequestBody CreateCommentRequest req) {
        User appUser = access.requireCompleted(user.getSubject());
        List<ProfileDtos.ValidationError> errors = new ArrayList<>();
        validateText(errors, "body", "El cuerpo", req.body(), MAX_COMMENT);
        if (!errors.isEmpty()) {
            return ResponseEntity.badRequest().body(new ProfileDtos.ValidationErrors(errors));
        }
        return ResponseEntity.status(HttpStatus.CREATED).body(posts.addComment(id, appUser, req.body().trim()));
    }

    @PutMapping("/posts/{id}/comments/{commentId}")
    @Operation(summary = "Editar comentario propio")
    public ResponseEntity<?> updateComment(@PathVariable Long id, @PathVariable Long commentId,
                                           @AuthenticationPrincipal OidcUser user, @RequestBody CreateCommentRequest req) {
        User appUser = access.requireCompleted(user.getSubject());
        List<ProfileDtos.ValidationError> errors = new ArrayList<>();
        validateText(errors, "body", "El comentario", req.body(), MAX_COMMENT);
        if (!errors.isEmpty()) {
            return ResponseEntity.badRequest().body(new ProfileDtos.ValidationErrors(errors));
        }
        String body = posts.updateComment(id, commentId, appUser, req.body().trim());
        return ResponseEntity.ok(Map.of("id", commentId, "body", body));
    }

    @DeleteMapping("/posts/{id}/comments/{commentId}")
    @Operation(summary = "Eliminar comentario propio")
    public ResponseEntity<Void> deleteComment(@PathVariable Long id, @PathVariable Long commentId,
                                              @AuthenticationPrincipal OidcUser user) {
        User appUser = access.requireCompleted(user.getSubject());
        posts.deleteComment(id, commentId, appUser);
        return ResponseEntity.noContent().build();
    }

    // ------------------------------------------------------------------ helpers

    private ForumSubject requireSubject(String code) {
        return forumSubjectRepository.findById(code)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Materia no encontrada"));
    }

    private List<ProfessorshipDto> toProfessorshipDtos(Collection<Professorship> list, Map<String, ForumSubject> subjects) {
        if (list.isEmpty()) return List.of();
        Map<Long, List<String>> professors = new HashMap<>();
        professorshipProfessorRepository.findByIdProfessorshipIdIn(list.stream().map(Professorship::getId).toList())
                .forEach(pp -> professors.computeIfAbsent(pp.getProfessorship().getId(), k -> new ArrayList<>()).add(pp.getProfessorName()));
        Map<Long, Integer> counts = posts.postCountsByProfessorship();
        List<ProfessorshipDto> result = new ArrayList<>();
        for (Professorship p : list) {
            ForumSubject subject = subjects.get(p.getSubject().getCode());
            if (subject == null) continue;
            result.add(new ProfessorshipDto(p.getId(), p.getName(), new SubjectDto(subject.getCode(), subject.getName()),
                    professors.getOrDefault(p.getId(), List.of()), counts.getOrDefault(p.getId(), 0)));
        }
        return result;
    }

    private static void validateText(List<ProfileDtos.ValidationError> errors, String field, String label, String value, int max) {
        if (value == null || value.isBlank()) {
            errors.add(new ProfileDtos.ValidationError(field, label + " es obligatorio"));
        } else if (value.trim().length() > max) {
            errors.add(new ProfileDtos.ValidationError(field, label + " no puede superar los " + max + " caracteres"));
        }
    }

    // ------------------------------------------------------------------ DTOs

    public record SubjectDto(String code, String name) {}
    public record TopicDto(Long id, String name) {}
    public record ProfessorshipDto(Long id, String name, SubjectDto subject, List<String> professors, int posts_count) {}
    public record ProfessorshipsResponse(List<ProfessorshipDto> mine, List<ProfessorshipDto> others) {}
    public record AuthorDto(Long id, String name, String avatar_url) {}
    public record LinkDto(Long id, String url) {}
    public record FileDto(Long id, String file_name, String file_path, String mime_type, long size_bytes) {}
    public record TagRefDto(String slug, String name) {}
    public record CommentDto(Long id, Long parent_id, Long root_id, int depth, AuthorDto author, String body,
                             OffsetDateTime created_at, boolean can_delete, boolean accepted, boolean can_accept,
                             int likes_count, int dislikes_count, String vote_by_me, int replies_count,
                             int descendants_count, List<CommentDto> preview_replies) {
        public CommentDto withPreviewReplies(List<CommentDto> previews) {
            return new CommentDto(id, parent_id, root_id, depth, author, body, created_at, can_delete, accepted,
                    can_accept, likes_count, dislikes_count, vote_by_me, replies_count, descendants_count, previews);
        }
    }
    public record CommentContextDto(Long id, AuthorDto author, String body, OffsetDateTime created_at) {}
    public record PostSummaryDto(Long id, String type, String title, String excerpt, AuthorDto author, OffsetDateTime created_at,
                                 SubjectDto subject, ProfessorshipDto professorship, TopicDto topic, String material_kind,
                                 int comments_count, int likes_count, int dislikes_count, String vote_by_me, boolean outdated,
                                 List<TagRefDto> tags) {
        public PostSummaryDto withTags(List<TagRefDto> newTags) {
            return new PostSummaryDto(id, type, title, excerpt, author, created_at, subject, professorship, topic, material_kind,
                    comments_count, likes_count, dislikes_count, vote_by_me, outdated, newTags);
        }
    }
    public record PostDetailDto(Long id, String type, String title, String body, String excerpt, AuthorDto author,
                                OffsetDateTime created_at, SubjectDto subject, ProfessorshipDto professorship, TopicDto topic,
                                String material_kind, int comments_count, int likes_count, int dislikes_count, String vote_by_me,
                                List<LinkDto> links, List<FileDto> files, boolean outdated, boolean can_mark_outdated,
                                List<TagRefDto> tags, Long parent_id, Long root_id, int depth, boolean accepted,
                                boolean can_accept, boolean can_delete, PostRef context_post, CommentContextDto context_parent) {}
    public record PageResponse<T>(List<T> items, int page, int size, int total_elements, int total_pages) {}
    public record CreatePostRequest(String subject_code, Long professorship_id, String title, String body,
                                    List<String> tags, List<String> links) {}
    public record CreateCommentRequest(String body) {}
    public record PostRef(Long id, String title) {}
    public record TagDto(Long id, String slug, String display_name, int usage_count) {}
}
