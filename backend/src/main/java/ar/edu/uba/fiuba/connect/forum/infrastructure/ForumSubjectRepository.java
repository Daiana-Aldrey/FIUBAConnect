package ar.edu.uba.fiuba.connect.forum.infrastructure;

import ar.edu.uba.fiuba.connect.forum.domain.ForumSubject;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ForumSubjectRepository extends JpaRepository<ForumSubject, String> {}
