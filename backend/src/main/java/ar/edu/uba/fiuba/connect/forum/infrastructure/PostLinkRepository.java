package ar.edu.uba.fiuba.connect.forum.infrastructure;

import ar.edu.uba.fiuba.connect.forum.domain.PostLink;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PostLinkRepository extends JpaRepository<PostLink, Long> {}
