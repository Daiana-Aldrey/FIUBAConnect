package ar.edu.uba.fiuba.connect.forum.infrastructure;

import ar.edu.uba.fiuba.connect.forum.domain.ProfessorshipProfessor;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ProfessorshipProfessorRepository extends JpaRepository<ProfessorshipProfessor, ProfessorshipProfessor.Id> {}
