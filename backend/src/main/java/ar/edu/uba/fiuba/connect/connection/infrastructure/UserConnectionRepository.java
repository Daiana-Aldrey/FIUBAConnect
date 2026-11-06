package ar.edu.uba.fiuba.connect.connection.infrastructure;

import ar.edu.uba.fiuba.connect.connection.domain.UserConnection;
import ar.edu.uba.fiuba.connect.user.domain.User;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface UserConnectionRepository extends JpaRepository<UserConnection, Long> {

    List<UserConnection> findByUserAOrUserBOrderByCreatedAtDesc(User userA, User userB);

    @Query("""
        SELECT uc FROM UserConnection uc
        WHERE uc.userA = :user OR uc.userB = :user
        ORDER BY uc.createdAt DESC
        """)
    List<UserConnection> findByUser(@Param("user") User user);

    // Verificar si dos usuarios están conectados
    @Query("""
        SELECT uc FROM UserConnection uc
        WHERE (uc.userA = :user1 AND uc.userB = :user2)
           OR (uc.userA = :user2 AND uc.userB = :user1)
        """)
    Optional<UserConnection> findConnectionBetween(@Param("user1") User user1, @Param("user2") User user2);

    // Verificar existencia de conexión (para guard de comunicación directa)
    @Query("""
        SELECT CASE WHEN COUNT(uc) > 0 THEN true ELSE false END
        FROM UserConnection uc
        WHERE (uc.userA = :user1 AND uc.userB = :user2)
           OR (uc.userA = :user2 AND uc.userB = :user1)
        """)
    boolean existsConnectionBetween(@Param("user1") User user1, @Param("user2") User user2);
}