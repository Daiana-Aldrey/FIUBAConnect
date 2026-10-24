package ar.edu.uba.fiuba.connect.user.infrastructure;

import ar.edu.uba.fiuba.connect.user.domain.SocialNetwork;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface SocialNetworkRepository extends JpaRepository<SocialNetwork, Long> {

    List<SocialNetwork> findAllByPersonalDataId(Long personalDataId);
}
