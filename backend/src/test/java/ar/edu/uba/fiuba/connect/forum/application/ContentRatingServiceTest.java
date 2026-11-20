package ar.edu.uba.fiuba.connect.forum.application;

import ar.edu.uba.fiuba.connect.forum.domain.Comment;
import ar.edu.uba.fiuba.connect.forum.domain.ContentRating;
import ar.edu.uba.fiuba.connect.forum.domain.Post;
import ar.edu.uba.fiuba.connect.forum.domain.PostType;
import ar.edu.uba.fiuba.connect.forum.infrastructure.CommentRepository;
import ar.edu.uba.fiuba.connect.forum.infrastructure.ContentRatingRepository;
import ar.edu.uba.fiuba.connect.forum.infrastructure.PostRepository;
import ar.edu.uba.fiuba.connect.user.domain.User;
import ar.edu.uba.fiuba.connect.user.infrastructure.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.server.ResponseStatusException;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.http.HttpStatus.*;

@ExtendWith(MockitoExtension.class)
class ContentRatingServiceTest {

    @Mock ContentRatingRepository ratingRepository;
    @Mock PostRepository postRepository;
    @Mock CommentRepository commentRepository;
    @Mock UserRepository userRepository;
    @Mock JdbcTemplate jdbcTemplate;

    private MutableClock clock;
    private ContentRatingService service;
    private User testUser;
    private Post testPost;

    static class MutableClock extends Clock {
        private Instant currentInstant;
        private final ZoneId zone;

        MutableClock(Instant initialInstant, ZoneId zone) {
            this.currentInstant = initialInstant;
            this.zone = zone;
        }

        @Override public ZoneId getZone() { return zone; }
        @Override public Clock withZone(ZoneId zone) { return new MutableClock(currentInstant, zone); }
        @Override public Instant instant() { return currentInstant; }

        public void advance(Duration duration) {
            this.currentInstant = this.currentInstant.plus(duration);
        }
    }

    @BeforeEach
    void setUp() {
        clock = new MutableClock(Instant.parse("2026-11-07T12:00:00Z"), ZoneId.of("UTC"));
        service = new ContentRatingService(
                ratingRepository,
                postRepository,
                commentRepository,
                userRepository,
                jdbcTemplate,
                3, // rate limit de 3 por minuto para facilitar test
                clock
        );

        testUser = mock(User.class);
        lenient().when(testUser.getId()).thenReturn(10L);
        lenient().when(testUser.getAccountStatus()).thenReturn("ACTIVE");

        testPost = mock(Post.class);
        lenient().when(testPost.getType()).thenReturn(PostType.QUESTION);
        lenient().when(testPost.isOutdated()).thenReturn(false);
    }

    private void mockActiveUserAndPost() {
        when(userRepository.findByGoogleId("user-10")).thenReturn(Optional.of(testUser));
        when(postRepository.findById(100L)).thenReturn(Optional.of(testPost));
    }

    @Test
    void rateContent_registraVotoNuevo() {
        mockActiveUserAndPost();
        when(ratingRepository.findByContentTypeAndContentIdAndUserId("POST_QUESTION", 100L, 10L))
                .thenReturn(Optional.empty());

        var result = service.rateContent("user-10",
                new ContentRatingService.RateContentRequest("POST_QUESTION", 100L, "LIKE"));

        assertEquals("LIKE", result.voteType());
        assertEquals("Voto registrado", result.message());
        verify(ratingRepository).save(any(ContentRating.class));
    }

    @Test
    void rateContent_permiteValorarPublicacionYComentarioPropio() {
        mockActiveUserAndPost();
        when(ratingRepository.findByContentTypeAndContentIdAndUserId("POST_QUESTION", 100L, 10L))
                .thenReturn(Optional.empty());

        var postResult = service.rateContent("user-10",
                new ContentRatingService.RateContentRequest("POST_QUESTION", 100L, "LIKE"));
        assertEquals("LIKE", postResult.voteType());
        assertEquals("Voto registrado", postResult.message());

        Comment ownComment = mock(Comment.class);
        when(ownComment.getPost()).thenReturn(testPost);
        when(commentRepository.findById(200L)).thenReturn(Optional.of(ownComment));
        when(ratingRepository.findByContentTypeAndContentIdAndUserId("COMMENT", 200L, 10L))
                .thenReturn(Optional.empty());

        var commentResult = service.rateContent("user-10",
                new ContentRatingService.RateContentRequest("COMMENT", 200L, "LIKE"));
        assertEquals("LIKE", commentResult.voteType());
        assertEquals("Voto registrado", commentResult.message());
        verify(ratingRepository, times(2)).save(any(ContentRating.class));
    }

    @Test
    void rateContent_prohibeValorarResenaPropia() {
        when(userRepository.findByGoogleId("user-10")).thenReturn(Optional.of(testUser));
        when(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM section_reviews WHERE id = ?", Integer.class, 300L))
                .thenReturn(1);
        when(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM section_reviews WHERE id = ? AND author_id = ?", Integer.class, 300L, 10L))
                .thenReturn(1);

        ResponseStatusException ex = assertThrows(ResponseStatusException.class, () ->
                service.rateContent("user-10",
                        new ContentRatingService.RateContentRequest("SECTION_REVIEW", 300L, "LIKE")));

        assertEquals(FORBIDDEN, ex.getStatusCode());
        assertTrue(ex.getReason().contains("propio"));
        verify(ratingRepository, never()).save(any());
    }

    @Test
    void rateLimit_noSePuedeEsquivarRetirandoYVolviendoAVotar() {
        mockActiveUserAndPost();

        // 1er voto: registrar voto LIKE
        when(ratingRepository.findByContentTypeAndContentIdAndUserId("POST_QUESTION", 100L, 10L))
                .thenReturn(Optional.empty());
        var res1 = service.rateContent("user-10",
                new ContentRatingService.RateContentRequest("POST_QUESTION", 100L, "LIKE"));
        assertEquals("Voto registrado", res1.message());

        // 2do voto: retirar voto haciendo toggle off (mismo voto LIKE)
        ContentRating existingRating = ContentRating.of("POST_QUESTION", 100L, testUser, ContentRating.VoteType.LIKE);
        when(ratingRepository.findByContentTypeAndContentIdAndUserId("POST_QUESTION", 100L, 10L))
                .thenReturn(Optional.of(existingRating));
        var res2 = service.rateContent("user-10",
                new ContentRatingService.RateContentRequest("POST_QUESTION", 100L, "LIKE"));
        assertEquals("Voto retirado", res2.message());
        verify(ratingRepository).delete(existingRating);

        // 3er voto: volver a votar LIKE
        when(ratingRepository.findByContentTypeAndContentIdAndUserId("POST_QUESTION", 100L, 10L))
                .thenReturn(Optional.empty());
        var res3 = service.rateContent("user-10",
                new ContentRatingService.RateContentRequest("POST_QUESTION", 100L, "LIKE"));
        assertEquals("Voto registrado", res3.message());

        // 4to intento: supera el límite (3 acciones en menos de 1 minuto)
        ResponseStatusException ex = assertThrows(ResponseStatusException.class, () ->
                service.rateContent("user-10",
                        new ContentRatingService.RateContentRequest("POST_QUESTION", 100L, "LIKE")));

        assertEquals(TOO_MANY_REQUESTS, ex.getStatusCode());
        assertTrue(ex.getReason().contains("Demasiadas valoraciones"));

        // Avanzar el reloj 61 segundos -> la ventana se desliza y debe permitir votar nuevamente
        clock.advance(Duration.ofSeconds(61));

        var resPostWait = service.rateContent("user-10",
                new ContentRatingService.RateContentRequest("POST_QUESTION", 100L, "LIKE"));
        assertEquals("Voto registrado", resPostWait.message());
    }

    @Test
    void removeRating_cuentaParaElRateLimitYNoPermiteSpam() {
        when(userRepository.findByGoogleId("user-10")).thenReturn(Optional.of(testUser));
        ContentRating existingRating = ContentRating.of("POST_QUESTION", 100L, testUser, ContentRating.VoteType.LIKE);
        when(ratingRepository.findByContentTypeAndContentIdAndUserId("POST_QUESTION", 100L, 10L))
                .thenReturn(Optional.of(existingRating));

        // Acción 1
        service.removeRating("user-10", "POST_QUESTION", 100L);
        // Acción 2
        service.removeRating("user-10", "POST_QUESTION", 100L);
        // Acción 3
        service.removeRating("user-10", "POST_QUESTION", 100L);

        // Acción 4 -> límite alcanzado
        ResponseStatusException ex = assertThrows(ResponseStatusException.class, () ->
                service.removeRating("user-10", "POST_QUESTION", 100L));
        assertEquals(TOO_MANY_REQUESTS, ex.getStatusCode());
    }
}
