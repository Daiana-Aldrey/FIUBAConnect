package ar.edu.uba.fiuba.connect.notification.domain;

import ar.edu.uba.fiuba.connect.forum.domain.Comment;
import ar.edu.uba.fiuba.connect.forum.domain.Post;
import ar.edu.uba.fiuba.connect.user.domain.User;
import jakarta.persistence.*;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;

@Entity
@Table(name = "notifications")
public class Notification {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @Column(name = "type", nullable = false, length = 50)
    private String type;

    @Column(name = "title", nullable = false, length = 255)
    private String title = "";

    @Column(name = "message", columnDefinition = "TEXT")
    private String message;

    @Column(name = "link_url", nullable = false, length = 500)
    private String linkUrl = "";

    @Column(name = "reference_id", length = 100)
    private String referenceId;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "actor_id")
    private User actor;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "post_id")
    private Post post;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "comment_id")
    private Comment comment;

    @Column(name = "read_at")
    private OffsetDateTime readAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private OffsetDateTime createdAt = OffsetDateTime.now(ZoneOffset.UTC);

    protected Notification() {}

    public static Notification create(User user,
                                      String type,
                                      String title,
                                      String message,
                                      String linkUrl,
                                      User actor,
                                      String referenceId,
                                      Post post,
                                      Comment comment) {
        Notification n = new Notification();
        n.user = user;
        n.type = type;
        n.title = title != null ? title : "";
        n.message = message;
        n.linkUrl = linkUrl != null ? linkUrl : "";
        n.actor = actor;
        n.referenceId = referenceId;
        n.post = post;
        n.comment = comment;
        n.createdAt = OffsetDateTime.now(ZoneOffset.UTC);
        return n;
    }

    public void markAsRead() {
        if (this.readAt == null) {
            this.readAt = OffsetDateTime.now(ZoneOffset.UTC);
        }
    }

    public boolean isRead() {
        return this.readAt != null;
    }

    public Long getId() { return id; }
    public User getUser() { return user; }
    public String getType() { return type; }
    public String getTitle() { return title; }
    public String getMessage() { return message; }
    public String getLinkUrl() { return linkUrl; }
    public String getReferenceId() { return referenceId; }
    public User getActor() { return actor; }
    public Post getPost() { return post; }
    public Comment getComment() { return comment; }
    public OffsetDateTime getReadAt() { return readAt; }
    public OffsetDateTime getCreatedAt() { return createdAt; }
}
