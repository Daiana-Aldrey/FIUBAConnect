package ar.edu.uba.fiuba.connect.forum.infrastructure;

import ar.edu.uba.fiuba.connect.forum.domain.ForumSubjectCode;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ForumSubjectCodeRepository extends JpaRepository<ForumSubjectCode, String> {}
