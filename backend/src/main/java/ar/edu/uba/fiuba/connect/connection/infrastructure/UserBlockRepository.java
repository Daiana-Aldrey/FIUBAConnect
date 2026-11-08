package ar.edu.uba.fiuba.connect.connection.infrastructure;

import ar.edu.uba.fiuba.connect.connection.domain.UserBlock;
import ar.edu.uba.fiuba.connect.user.domain.User;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface UserBlockRepository extends JpaRepository<UserBlock, Long> {

    Optional<UserBlock> findByBlockerAndBlocked(User blocker, User blocked);

    // Verificar si hay bloqueo en cualquiera de las dos direcciones
    @Query("""
        SELECT ub FROM UserBlock ub
        WHERE (ub.blocker = :user1 AND ub.blocked = :user2)
           OR (ub.blocker = :user2 AND ub.blocked = :user1)
        """)
    Optional<UserBlock> findBlockBetween(@Param("user1") User user1, @Param("user2") User user2);

    // Verificar si un usuario ha bloqueado a otro
    boolean existsByBlockerAndBlocked(User blocker, User blocked);

    // Verificar si un usuario está bloqueado por otro
    boolean existsByBlockedAndBlocker(User blocked, User blocker);
}