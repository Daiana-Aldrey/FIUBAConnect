package ar.edu.uba.fiuba.connect.forum.infrastructure;

import ar.edu.uba.fiuba.connect.forum.domain.Comment;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CommentRepository extends JpaRepository<Comment, Long> {}
