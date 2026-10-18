package ar.edu.uba.fiuba.connect.user.infrastructure;

import ar.edu.uba.fiuba.connect.user.domain.UserInterest;
import org.springframework.data.jpa.repository.JpaRepository;

public interface UserInterestRepository extends JpaRepository<UserInterest, Long> {
}
