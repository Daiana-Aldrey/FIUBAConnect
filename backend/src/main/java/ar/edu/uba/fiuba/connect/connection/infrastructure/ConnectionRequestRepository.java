package ar.edu.uba.fiuba.connect.connection.infrastructure;

import ar.edu.uba.fiuba.connect.connection.domain.ConnectionRequest;
import ar.edu.uba.fiuba.connect.connection.domain.ConnectionRequestStatus;
import ar.edu.uba.fiuba.connect.user.domain.User;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface ConnectionRequestRepository extends JpaRepository<ConnectionRequest, Long> {

    List<ConnectionRequest> findByFromUserOrderByCreatedAtDesc(User fromUser);

    List<ConnectionRequest> findByToUserOrderByCreatedAtDesc(User toUser);

    Optional<ConnectionRequest> findByFromUserAndToUserAndStatus(User fromUser, User toUser, ConnectionRequestStatus status);

    @Query("SELECT cr FROM ConnectionRequest cr WHERE cr.fromUser = :user AND cr.status = :status ORDER BY cr.createdAt DESC")
    List<ConnectionRequest> findByFromUserAndStatus(User user, ConnectionRequestStatus status);

    @Query("SELECT cr FROM ConnectionRequest cr WHERE cr.toUser = :user AND cr.status = :status ORDER BY cr.createdAt DESC")
    List<ConnectionRequest> findByToUserAndStatus(User user, ConnectionRequestStatus status);

    // Verificar si existe alguna solicitud pendiente entre dos usuarios (en cualquier dirección)
    @Query("""
        SELECT cr FROM ConnectionRequest cr
        WHERE cr.status = 'PENDING'
        AND ((cr.fromUser = :user1 AND cr.toUser = :user2) OR (cr.fromUser = :user2 AND cr.toUser = :user1))
        """)
    Optional<ConnectionRequest> findPendingBetween(@Param("user1") User user1, @Param("user2") User user2);

    // Contar solicitudes pendientes enviadas por un usuario (para rate limiting)
    long countByFromUserAndStatus(User fromUser, ConnectionRequestStatus status);

    // Buscar solicitud por ID asegurando que pertenece al usuario (para autorización)
    Optional<ConnectionRequest> findByIdAndFromUser(Long id, User fromUser);
    Optional<ConnectionRequest> findByIdAndToUser(Long id, User toUser);
}