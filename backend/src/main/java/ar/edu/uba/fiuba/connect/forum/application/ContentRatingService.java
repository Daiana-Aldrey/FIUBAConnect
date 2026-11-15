package ar.edu.uba.fiuba.connect.forum.application;

import ar.edu.uba.fiuba.connect.forum.domain.Comment;
import ar.edu.uba.fiuba.connect.forum.domain.ContentRating;
import ar.edu.uba.fiuba.connect.forum.domain.Post;
import ar.edu.uba.fiuba.connect.forum.infrastructure.CommentRepository;
import ar.edu.uba.fiuba.connect.forum.infrastructure.ContentRatingRepository;
import ar.edu.uba.fiuba.connect.forum.infrastructure.PostRepository;
import ar.edu.uba.fiuba.connect.user.domain.User;
import ar.edu.uba.fiuba.connect.user.infrastructure.UserRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

import static org.springframework.http.HttpStatus.*;

@Service
@Transactional
public class ContentRatingService {

    private final ContentRatingRepository ratingRepository;
    private final PostRepository postRepository;
    private final CommentRepository commentRepository;
    private final UserRepository userRepository;
    private final JdbcTemplate jdbcTemplate;

    private final int rateLimitPerMinute;
    private final Clock clock;
    private final ConcurrentHashMap<Long, Deque<Instant>> userActionTimestamps = new ConcurrentHashMap<>();
    private ForumInteractionService interactions;

    /** Opcional para no acoplar los tests unitarios al grafo de recomendación. */
    @Autowired(required = false)
    void setInteractions(ForumInteractionService interactions) {
        this.interactions = interactions;
    }

    @Autowired
    public ContentRatingService(ContentRatingRepository ratingRepository,
                                PostRepository postRepository,
                                CommentRepository commentRepository,
                                UserRepository userRepository,
                                JdbcTemplate jdbcTemplate,
                                @Value("${app.rating.rate-limit-per-minute:30}") int rateLimitPerMinute) {
        this(ratingRepository, postRepository, commentRepository, userRepository, jdbcTemplate, rateLimitPerMinute, Clock.systemUTC());
    }

    public ContentRatingService(ContentRatingRepository ratingRepository,
                                PostRepository postRepository,
                                CommentRepository commentRepository,
                                UserRepository userRepository,
                                JdbcTemplate jdbcTemplate,
                                int rateLimitPerMinute,
                                Clock clock) {
        this.ratingRepository = ratingRepository;
        this.postRepository = postRepository;
        this.commentRepository = commentRepository;
        this.userRepository = userRepository;
        this.jdbcTemplate = jdbcTemplate;
        this.rateLimitPerMinute = rateLimitPerMinute;
        this.clock = clock;
    }

    public RatingResult rateContent(String userGoogleId, RateContentRequest request) {
        User user = requireActiveUser(userGoogleId);
        recordAndCheckRateLimit(user.getId());

        // Validar tipo de contenido
        if (!isRateableContentType(request.contentType())) {
            throw new ResponseStatusException(BAD_REQUEST, "Tipo de contenido no valorable");
        }

        // Verificar que el contenido existe y es elegible
        validateContentEligible(request.contentType(), request.contentId());

        // Verificar que no es contenido propio
        validateNotOwnContent(user, request.contentType(), request.contentId());

        // Validar valor de voto
        ContentRating.VoteType voteType;
        try {
            voteType = ContentRating.VoteType.valueOf(request.voteType().toUpperCase());
        } catch (IllegalArgumentException e) {
            throw new ResponseStatusException(BAD_REQUEST, "Voto inválido. Debe ser LIKE o DISLIKE");
        }

        // Buscar valoración existente
        Optional<ContentRating> existing = ratingRepository.findByContentTypeAndContentIdAndUserId(
                request.contentType(), request.contentId(), user.getId());

        if (existing.isPresent()) {
            ContentRating rating = existing.get();
            if (rating.getVoteType() == voteType) {
                // Mismo voto -> retirar (toggle off)
                ratingRepository.delete(rating);
                trackVote(user, request.contentType(), request.contentId(), voteType, null);
                return buildResult(request.contentType(), request.contentId(), null, "Voto retirado");
            } else {
                // Cambio de voto
                ContentRating.VoteType previous = rating.getVoteType();
                rating.setVoteType(voteType);
                ratingRepository.save(rating);
                trackVote(user, request.contentType(), request.contentId(), previous, voteType);
                return buildResult(request.contentType(), request.contentId(), voteType, "Voto actualizado");
            }
        } else {
            // Nueva valoración
            ContentRating rating = ContentRating.of(request.contentType(), request.contentId(), user, voteType);
            ratingRepository.save(rating);
            trackVote(user, request.contentType(), request.contentId(), null, voteType);
            return buildResult(request.contentType(), request.contentId(), voteType, "Voto registrado");
        }
    }

    public RatingResult removeRating(String userGoogleId, String contentType, Long contentId) {
        User user = requireActiveUser(userGoogleId);
        recordAndCheckRateLimit(user.getId());

        if (!isRateableContentType(contentType)) {
            throw new ResponseStatusException(BAD_REQUEST, "Tipo de contenido no valorable");
        }

        Optional<ContentRating> existing = ratingRepository.findByContentTypeAndContentIdAndUserId(
                contentType, contentId, user.getId());

        if (existing.isEmpty()) {
            throw new ResponseStatusException(NOT_FOUND, "No tienes una valoración en este contenido");
        }

        ContentRating.VoteType previous = existing.get().getVoteType();
        ratingRepository.delete(existing.get());
        trackVote(user, contentType, contentId, previous, null);
        return buildResult(contentType, contentId, null, "Voto retirado");
    }

    @Transactional(readOnly = true)
    public RatingSummary getRatingSummary(String contentType, Long contentId) {
        if (!isRateableContentType(contentType)) {
            throw new ResponseStatusException(BAD_REQUEST, "Tipo de contenido no valorable");
        }

        long likes = ratingRepository.countByContentTypeAndContentIdAndVoteType(contentType, contentId, ContentRating.VoteType.LIKE);
        long dislikes = ratingRepository.countByContentTypeAndContentIdAndVoteType(contentType, contentId, ContentRating.VoteType.DISLIKE);
        long total = likes + dislikes;

        return new RatingSummary(contentType, contentId, (int) likes, (int) dislikes, (int) total, total == 0);
    }

    @Transactional(readOnly = true)
    public UserVoteDTO getUserVote(String userGoogleId, String contentType, Long contentId) {
        User user = requireActiveUser(userGoogleId);

        Optional<ContentRating> rating = ratingRepository.findByContentTypeAndContentIdAndUserId(contentType, contentId, user.getId());

        return new UserVoteDTO(
                rating.map(ContentRating::getVoteType).map(Enum::name).orElse(null)
        );
    }

    /** Refleja el voto sobre una publicación como arista del grafo de recomendación. */
    private void trackVote(User user, String contentType, Long contentId,
                           ContentRating.VoteType previous, ContentRating.VoteType current) {
        if (interactions == null || !contentType.startsWith("POST_")) return;
        if (previous != null) {
            interactions.retract(user.getId(), contentId, ForumInteractionService.fromVote(previous.name()));
        }
        if (current != null) {
            interactions.record(user.getId(), contentId, ForumInteractionService.fromVote(current.name()));
        }
    }

    private void recordAndCheckRateLimit(Long userId) {
        if (rateLimitPerMinute <= 0) return;
        Instant now = clock.instant();
        Instant cutoff = now.minus(1, ChronoUnit.MINUTES);

        if (userActionTimestamps.size() > 1000) {
            userActionTimestamps.entrySet().removeIf(entry -> {
                Deque<Instant> q = entry.getValue();
                return q == null || q.isEmpty() || q.peekLast().isBefore(cutoff);
            });
        }

        userActionTimestamps.compute(userId, (id, timestamps) -> {
            if (timestamps == null) {
                timestamps = new ArrayDeque<>();
            } else {
                while (!timestamps.isEmpty() && timestamps.peekFirst().isBefore(cutoff)) {
                    timestamps.pollFirst();
                }
            }

            if (timestamps.size() >= rateLimitPerMinute) {
                throw new ResponseStatusException(TOO_MANY_REQUESTS, "Demasiadas valoraciones en poco tiempo");
            }

            timestamps.addLast(now);
            return timestamps;
        });
    }

    private void validateContentEligible(String contentType, Long contentId) {
        switch (contentType) {
            case "POST_QUESTION", "POST_MATERIAL" -> {
                Post post = postRepository.findById(contentId)
                        .orElseThrow(() -> new ResponseStatusException(NOT_FOUND, "Publicación no encontrada"));
                // Desde V19 las publicaciones unificadas no tienen type: se valoran como POST_QUESTION.
                String expected = post.getType() == null ? "QUESTION" : post.getType().name();
                if (!expected.equals(contentType.replace("POST_", ""))) {
                    throw new ResponseStatusException(BAD_REQUEST, "Tipo de publicación no coincide");
                }
                if (post.isOutdated()) {
                    throw new ResponseStatusException(CONFLICT, "El contenido está desactualizado y no puede valorarse");
                }
            }
            case "COMMENT" -> {
                Comment comment = commentRepository.findById(contentId)
                        .orElseThrow(() -> new ResponseStatusException(NOT_FOUND, "Comentario no encontrado"));
                if (comment.getPost().isOutdated()) {
                    throw new ResponseStatusException(CONFLICT, "El contenido está desactualizado y no puede valorarse");
                }
            }
            case "SECTION_REVIEW" -> {
                Integer exists = jdbcTemplate.queryForObject(
                        "SELECT COUNT(*) FROM section_reviews WHERE id = ?", Integer.class, contentId);
                if (exists == null || exists == 0) {
                    throw new ResponseStatusException(NOT_FOUND, "Reseña no encontrada");
                }
            }
            default -> throw new ResponseStatusException(BAD_REQUEST, "Tipo de contenido no soportado");
        }
    }

    private void validateNotOwnContent(User user, String contentType, Long contentId) {
        boolean isOwn = switch (contentType) {
            case "POST_QUESTION", "POST_MATERIAL" ->
                    postRepository.existsByIdAndAuthor(contentId, user);
            case "COMMENT" ->
                    commentRepository.existsByIdAndAuthor(contentId, user);
            case "SECTION_REVIEW" -> {
                Integer count = jdbcTemplate.queryForObject(
                        "SELECT COUNT(*) FROM section_reviews WHERE id = ? AND author_id = ?",
                        Integer.class, contentId, user.getId());
                yield count != null && count > 0;
            }
            default -> false;
        };

        if (isOwn) {
            throw new ResponseStatusException(FORBIDDEN, "No puedes valorar tu propio contenido");
        }
    }

    private boolean isRateableContentType(String contentType) {
        return switch (contentType) {
            case "POST_QUESTION", "POST_MATERIAL", "COMMENT", "SECTION_REVIEW" -> true;
            default -> false;
        };
    }

    private User requireActiveUser(String googleId) {
        User user = userRepository.findByGoogleId(googleId)
                .orElseThrow(() -> new ResponseStatusException(UNAUTHORIZED, "No hay una sesión activa"));
        if (!"ACTIVE".equals(user.getAccountStatus())) {
            throw new ResponseStatusException(FORBIDDEN, "Tu cuenta no está activa");
        }
        return user;
    }

    private RatingResult buildResult(String contentType, Long contentId, ContentRating.VoteType voteType, String message) {
        RatingSummary summary = getRatingSummary(contentType, contentId);
        return new RatingResult(
                contentType,
                contentId,
                voteType != null ? voteType.name() : null,
                summary.likes(),
                summary.dislikes(),
                summary.total(),
                summary.noRatings(),
                message
        );
    }

    // DTOs
    public record RateContentRequest(String contentType, Long contentId, String voteType) {}

    public record RatingResult(
            String contentType,
            Long contentId,
            String voteType, // LIKE, DISLIKE, or null if removed
            int likes,
            int dislikes,
            int total,
            boolean noRatings,
            String message
    ) {}

    public record RatingSummary(
            String contentType,
            Long contentId,
            int likes,
            int dislikes,
            int total,
            boolean noRatings
    ) {}

    public record UserVoteDTO(String voteType) {}
}