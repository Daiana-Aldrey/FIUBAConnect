package ar.edu.uba.fiuba.connect.connection.infrastructure;

import ar.edu.uba.fiuba.connect.connection.domain.ConnectionRejectionCooldown;
import ar.edu.uba.fiuba.connect.user.domain.User;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.OffsetDateTime;
import java.util.Optional;

@Repository
public interface ConnectionRejectionCooldownRepository extends JpaRepository<ConnectionRejectionCooldown, Long> {

    Optional<ConnectionRejectionCooldown> findByRequesterAndTarget(User requester, User target);

    @Query("""
        SELECT crc FROM ConnectionRejectionCooldown crc
        WHERE crc.requester = :requester AND crc.target = :target
        AND crc.rejectedAt > :cutoff
        """)
    Optional<ConnectionRejectionCooldown> findActiveCooldown(
            @Param("requester") User requester,
            @Param("target") User target,
            @Param("cutoff") OffsetDateTime cutoff);

    void deleteByRequesterAndTarget(User requester, User target);
}