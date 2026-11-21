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
import jakarta.persistence.JoinColumns;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.OffsetDateTime;

@Entity
@Table(name = "posts")
public class Post {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne
    @JoinColumn(name = "author_id", nullable = false)
    private User author;

    @Enumerated(EnumType.STRING)
    @Column(name = "type", nullable = false)
    private PostType type;

    @Column(name = "subject_code", nullable = false)
    private String subjectCode;

    @Column(name = "professorship_id")
    private Long professorshipId;

    @Column(name = "topic_id", nullable = false)
    private Long topicId;

    @ManyToOne
    @JoinColumn(name = "subject_code", insertable = false, updatable = false)
    private ForumSubject subject;

    @ManyToOne
    @JoinColumns({
        @JoinColumn(name = "professorship_id", referencedColumnName = "id", insertable = false, updatable = false),
        @JoinColumn(name = "subject_code", referencedColumnName = "subject_code", insertable = false, updatable = false)
    })
    private Professorship professorship;

    @ManyToOne
    @JoinColumns({
        @JoinColumn(name = "topic_id", referencedColumnName = "id", insertable = false, updatable = false),
        @JoinColumn(name = "subject_code", referencedColumnName = "subject_code", insertable = false, updatable = false)
    })
    private Topic topic;

    @Column(name = "title", nullable = false)
    private String title;

    @Column(name = "body", nullable = false)
    private String body;

    @Enumerated(EnumType.STRING)
    @Column(name = "material_kind")
    private MaterialKind materialKind;

    @Column(name = "created_at", nullable = false, updatable = false)
    private OffsetDateTime createdAt = OffsetDateTime.now();

    @Column(name = "outdated", nullable = false)
    private boolean outdated;

    @Column(name = "parent_id")
    private Long parentId;

    @Column(name = "root_id")
    private Long rootId;

    @Column(name = "depth", nullable = false)
    private int depth;

    @Column(name = "accepted", nullable = false)
    private boolean accepted;

    public boolean isOutdated() { return outdated; }

    protected Post() {}

    public Long getId() { return id; }
    public User getAuthor() { return author; }
    public PostType getType() { return type; }
    public ForumSubject getSubject() { return subject; }
    public Professorship getProfessorship() { return professorship; }
    public Topic getTopic() { return topic; }
    public String getTitle() { return title; }
    public String getBody() { return body; }
    public MaterialKind getMaterialKind() { return materialKind; }
    public OffsetDateTime getCreatedAt() { return createdAt; }
    public Long getRootId() { return rootId; }
}
