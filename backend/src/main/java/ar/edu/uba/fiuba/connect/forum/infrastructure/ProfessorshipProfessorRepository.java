package ar.edu.uba.fiuba.connect.forum.infrastructure;

import ar.edu.uba.fiuba.connect.forum.domain.ProfessorshipProfessor;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;

public interface ProfessorshipProfessorRepository extends JpaRepository<ProfessorshipProfessor, ProfessorshipProfessor.Id> {
    List<ProfessorshipProfessor> findByIdProfessorshipIdIn(Collection<Long> professorshipIds);
}
