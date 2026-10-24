package ar.edu.uba.fiuba.connect.career.infrastructure;

import ar.edu.uba.fiuba.connect.career.domain.Career;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface CareerRepository extends JpaRepository<Career, Long> {
	Optional<Career> findByCode(String code);
}
