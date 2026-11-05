package ar.edu.uba.fiuba.connect.forum.infrastructure;

import ar.edu.uba.fiuba.connect.forum.domain.Topic;
import org.springframework.data.jpa.repository.JpaRepository;

public interface TopicRepository extends JpaRepository<Topic, Long> {}
