package ar.edu.uba.fiuba.connect.career.infrastructure;

import ar.edu.uba.fiuba.connect.career.domain.Career;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CareerRepository extends JpaRepository<Career, String> {
}
