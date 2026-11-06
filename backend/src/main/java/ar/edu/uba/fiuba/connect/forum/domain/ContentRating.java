package ar.edu.uba.fiuba.connect.forum.domain;

import ar.edu.uba.fiuba.connect.user.domain.User;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.OffsetDateTime;

@Entity
@Table(name = "content_ratings")
public class ContentRating {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "content_type", nullable = false, length = 30)
    private String contentType;

    @Column(name = "content_id", nullable = false)
    private Long contentId;

    @ManyToOne
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @Enumerated(EnumType.STRING)
    @Column(name = "vote_type", nullable = false, length = 10)
    private VoteType voteType;

    @Column(name = "created_at", nullable = false, updatable = false)
    private OffsetDateTime createdAt;

    protected ContentRating() {}

    public static ContentRating of(String contentType, Long contentId, User user, VoteType voteType) {
        ContentRating rating = new ContentRating();
        rating.contentType = contentType;
        rating.contentId = contentId;
        rating.user = user;
        rating.voteType = voteType;
        rating.createdAt = OffsetDateTime.now();
        return rating;
    }

    public Long getId() { return id; }
    public String getContentType() { return contentType; }
    public Long getContentId() { return contentId; }
    public User getUser() { return user; }
    public VoteType getVoteType() { return voteType; }
    public OffsetDateTime getCreatedAt() { return createdAt; }

    public void setVoteType(VoteType voteType) {
        this.voteType = voteType;
    }

    public enum VoteType {
        LIKE, DISLIKE
    }
}