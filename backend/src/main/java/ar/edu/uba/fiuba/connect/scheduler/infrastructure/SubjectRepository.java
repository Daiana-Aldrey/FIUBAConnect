package ar.edu.uba.fiuba.connect.scheduler.infrastructure;

import ar.edu.uba.fiuba.connect.scheduler.domain.Subject;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SubjectRepository extends JpaRepository<Subject, Long> {
}