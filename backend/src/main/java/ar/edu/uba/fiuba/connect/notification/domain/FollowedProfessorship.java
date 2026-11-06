package ar.edu.uba.fiuba.connect.notification.domain;

import ar.edu.uba.fiuba.connect.forum.domain.Professorship;
import ar.edu.uba.fiuba.connect.user.domain.User;
import jakarta.persistence.*;
import java.io.Serializable;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Objects;

@Entity
@Table(name = "followed_professorships")
@IdClass(FollowedProfessorship.FollowedProfessorshipId.class)
public class FollowedProfessorship {

    @Id
    @Column(name = "user_id")
    private Long userId;

    @Id
    @Column(name = "professorship_id")
    private Long professorshipId;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id", insertable = false, updatable = false)
    private User user;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "professorship_id", insertable = false, updatable = false)
    private Professorship professorship;

    @Column(name = "created_at", nullable = false, updatable = false)
    private OffsetDateTime createdAt = OffsetDateTime.now(ZoneOffset.UTC);

    protected FollowedProfessorship() {}

    public FollowedProfessorship(Long userId, Long professorshipId) {
        this.userId = userId;
        this.professorshipId = professorshipId;
        this.createdAt = OffsetDateTime.now(ZoneOffset.UTC);
    }

    public Long getUserId() { return userId; }
    public Long getProfessorshipId() { return professorshipId; }
    public OffsetDateTime getCreatedAt() { return createdAt; }

    public static class FollowedProfessorshipId implements Serializable {
        private Long userId;
        private Long professorshipId;

        public FollowedProfessorshipId() {}

        public FollowedProfessorshipId(Long userId, Long professorshipId) {
            this.userId = userId;
            this.professorshipId = professorshipId;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (o == null || getClass() != o.getClass()) return false;
            FollowedProfessorshipId that = (FollowedProfessorshipId) o;
            return Objects.equals(userId, that.userId) && Objects.equals(professorshipId, that.professorshipId);
        }

        @Override
        public int hashCode() {
            return Objects.hash(userId, professorshipId);
        }
    }
}
