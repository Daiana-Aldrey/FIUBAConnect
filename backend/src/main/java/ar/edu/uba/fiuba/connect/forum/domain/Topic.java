package ar.edu.uba.fiuba.connect.forum.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

@Entity
@Table(name = "topics", uniqueConstraints = {
    @UniqueConstraint(columnNames = {"subject_code", "name"}),
    @UniqueConstraint(columnNames = {"id", "subject_code"})
})
public class Topic {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "subject_code", nullable = false)
    private String subjectCode;

    @ManyToOne
    @JoinColumn(name = "subject_code", insertable = false, updatable = false)
    private ForumSubject subject;

    @Column(name = "name", nullable = false)
    private String name;

    @Column(name = "position", nullable = false)
    private Integer position = 0;

    protected Topic() {}

    public Long getId() { return id; }
    public ForumSubject getSubject() { return subject; }
    public String getName() { return name; }
    public Integer getPosition() { return position; }
}
