package ar.edu.uba.fiuba.connect.forum.domain;

import ar.edu.uba.fiuba.connect.user.domain.User;
import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.MapsId;
import jakarta.persistence.Table;
import java.io.Serializable;
import java.time.OffsetDateTime;
import java.util.Objects;

@Entity
@Table(name = "material_ratings")
public class MaterialRating {

    @Embeddable
    public static class Id implements Serializable {
        @Column(name = "post_id")
        private Long postId;
        @Column(name = "user_id")
        private Long userId;

        public Id() {}
        public Id(Long postId, Long userId) {
            this.postId = postId;
            this.userId = userId;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (o == null || getClass() != o.getClass()) return false;
            Id id = (Id) o;
            return Objects.equals(postId, id.postId) && Objects.equals(userId, id.userId);
        }
        @Override
        public int hashCode() { return Objects.hash(postId, userId); }
    }

    @EmbeddedId
    private Id id;

    @MapsId("postId")
    @ManyToOne
    @JoinColumn(name = "post_id")
    private Post post;

    @MapsId("userId")
    @ManyToOne
    @JoinColumn(name = "user_id")
    private User user;

    @Column(name = "created_at", nullable = false, updatable = false)
    private OffsetDateTime createdAt = OffsetDateTime.now();

    @Column(name = "vote_type", nullable = false)
    private String voteType = "LIKE";

    protected MaterialRating() {}
}
