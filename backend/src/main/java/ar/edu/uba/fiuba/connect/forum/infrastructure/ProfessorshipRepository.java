package ar.edu.uba.fiuba.connect.forum.infrastructure;

import ar.edu.uba.fiuba.connect.forum.domain.Professorship;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ProfessorshipRepository extends JpaRepository<Professorship, Long> {}
