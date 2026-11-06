package ar.edu.uba.fiuba.connect.notification.domain;

import ar.edu.uba.fiuba.connect.forum.domain.ForumSubject;
import ar.edu.uba.fiuba.connect.user.domain.User;
import jakarta.persistence.*;
import java.io.Serializable;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Objects;

@Entity
@Table(name = "followed_subjects")
@IdClass(FollowedSubject.FollowedSubjectId.class)
public class FollowedSubject {

    @Id
    @Column(name = "user_id")
    private Long userId;

    @Id
    @Column(name = "subject_code", length = 10)
    private String subjectCode;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id", insertable = false, updatable = false)
    private User user;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "subject_code", insertable = false, updatable = false)
    private ForumSubject forumSubject;

    @Column(name = "created_at", nullable = false, updatable = false)
    private OffsetDateTime createdAt = OffsetDateTime.now(ZoneOffset.UTC);

    protected FollowedSubject() {}

    public FollowedSubject(Long userId, String subjectCode) {
        this.userId = userId;
        this.subjectCode = subjectCode;
        this.createdAt = OffsetDateTime.now(ZoneOffset.UTC);
    }

    public Long getUserId() { return userId; }
    public String getSubjectCode() { return subjectCode; }
    public OffsetDateTime getCreatedAt() { return createdAt; }

    public static class FollowedSubjectId implements Serializable {
        private Long userId;
        private String subjectCode;

        public FollowedSubjectId() {}

        public FollowedSubjectId(Long userId, String subjectCode) {
            this.userId = userId;
            this.subjectCode = subjectCode;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (o == null || getClass() != o.getClass()) return false;
            FollowedSubjectId that = (FollowedSubjectId) o;
            return Objects.equals(userId, that.userId) && Objects.equals(subjectCode, that.subjectCode);
        }

        @Override
        public int hashCode() {
            return Objects.hash(userId, subjectCode);
        }
    }
}
