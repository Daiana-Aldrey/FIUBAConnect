package ar.edu.uba.fiuba.connect.forum.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

@Entity
@Table(name = "forum_subject_codes")
public class ForumSubjectCode {
    @Id
    @Column(name = "code")
    private String code;

    @ManyToOne
    @JoinColumn(name = "forum_subject_code", nullable = false)
    private ForumSubject forumSubject;

    protected ForumSubjectCode() {}

    public ForumSubjectCode(String code, ForumSubject forumSubject) {
        this.code = code;
        this.forumSubject = forumSubject;
    }

    public String getCode() { return code; }
    public ForumSubject getForumSubject() { return forumSubject; }
}
