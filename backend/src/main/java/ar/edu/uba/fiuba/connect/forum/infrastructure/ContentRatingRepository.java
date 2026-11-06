package ar.edu.uba.fiuba.connect.forum.infrastructure;

import ar.edu.uba.fiuba.connect.forum.domain.ContentRating;
import ar.edu.uba.fiuba.connect.user.domain.User;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface ContentRatingRepository extends JpaRepository<ContentRating, Long> {

    Optional<ContentRating> findByContentTypeAndContentIdAndUserId(String contentType, Long contentId, Long userId);

    List<ContentRating> findByContentTypeAndContentId(String contentType, Long contentId);

    @Query("""
        SELECT cr FROM ContentRating cr
        WHERE cr.contentType = :contentType AND cr.contentId = :contentId
        AND cr.voteType = :voteType
        """)
    List<ContentRating> findByContentTypeAndContentIdAndVoteType(
            @Param("contentType") String contentType,
            @Param("contentId") Long contentId,
            @Param("voteType") ContentRating.VoteType voteType);

    long countByContentTypeAndContentIdAndVoteType(
            String contentType, Long contentId, ContentRating.VoteType voteType);

    long countByContentTypeAndContentId(String contentType, Long contentId);

    // Para rate limiting: contar valoraciones de un usuario en ventana de tiempo
    @Query("""
        SELECT COUNT(cr) FROM ContentRating cr
        WHERE cr.user = :user AND cr.createdAt > :since
        """)
    long countByUserAndCreatedAtAfter(@Param("user") User user, @Param("since") java.time.OffsetDateTime since);
}