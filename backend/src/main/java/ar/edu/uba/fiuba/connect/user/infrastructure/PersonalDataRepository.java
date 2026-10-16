package ar.edu.uba.fiuba.connect.user.infrastructure;

import ar.edu.uba.fiuba.connect.user.domain.PersonalData;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface PersonalDataRepository extends JpaRepository<PersonalData, Long> {

    Optional<PersonalData> findByUserId(Long userId);
}
