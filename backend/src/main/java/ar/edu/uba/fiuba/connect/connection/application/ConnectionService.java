package ar.edu.uba.fiuba.connect.connection.application;

import ar.edu.uba.fiuba.connect.connection.domain.ConnectionRejectionCooldown;
import ar.edu.uba.fiuba.connect.connection.domain.ConnectionRequest;
import ar.edu.uba.fiuba.connect.connection.domain.ConnectionRequestStatus;
import ar.edu.uba.fiuba.connect.connection.domain.UserBlock;
import ar.edu.uba.fiuba.connect.connection.domain.UserConnection;
import ar.edu.uba.fiuba.connect.connection.infrastructure.ConnectionRejectionCooldownRepository;
import ar.edu.uba.fiuba.connect.connection.infrastructure.ConnectionRequestRepository;
import ar.edu.uba.fiuba.connect.connection.infrastructure.UserBlockRepository;
import ar.edu.uba.fiuba.connect.connection.infrastructure.UserConnectionRepository;
import ar.edu.uba.fiuba.connect.user.domain.User;
import ar.edu.uba.fiuba.connect.user.infrastructure.UserRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.OffsetDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;

import static org.springframework.http.HttpStatus.*;

@Service
@Transactional
public class ConnectionService {

    private final UserRepository userRepository;
    private final ConnectionRequestRepository requestRepository;
    private final UserConnectionRepository connectionRepository;
    private final UserBlockRepository blockRepository;
    private final ConnectionRejectionCooldownRepository cooldownRepository;
    private final JdbcTemplate jdbcTemplate;

    private final int rejectionCooldownHours;

    public ConnectionService(UserRepository userRepository,
                             ConnectionRequestRepository requestRepository,
                             UserConnectionRepository connectionRepository,
                             UserBlockRepository blockRepository,
                             ConnectionRejectionCooldownRepository cooldownRepository,
                             JdbcTemplate jdbcTemplate,
                             @Value("${app.connection.rejection-cooldown-hours:24}") int rejectionCooldownHours) {
        this.userRepository = userRepository;
        this.requestRepository = requestRepository;
        this.connectionRepository = connectionRepository;
        this.blockRepository = blockRepository;
        this.cooldownRepository = cooldownRepository;
        this.jdbcTemplate = jdbcTemplate;
        this.rejectionCooldownHours = rejectionCooldownHours;
    }

    // ========== CREAR SOLICITUD ==========

    public ConnectionRequestDTO createRequest(String requesterGoogleId, Long targetUserId) {
        User requester = requireActiveUser(requesterGoogleId);
        User target = userRepository.findById(targetUserId)
                .orElseThrow(() -> new ResponseStatusException(NOT_FOUND, "Usuario destino no encontrado"));

        validateCanRequest(requester, target);

        // Verificar si ya existe solicitud pendiente en cualquier dirección
        Optional<ConnectionRequest> existingPending = requestRepository.findPendingBetween(requester, target);
        if (existingPending.isPresent()) {
            ConnectionRequest existing = existingPending.get();
            if (existing.getFromUser().getId().equals(requester.getId())) {
                throw new ResponseStatusException(CONFLICT, "Ya tienes una solicitud pendiente con este usuario");
            } else {
                // Solicitud inversa pendiente: informar para que el usuario la gestione
                throw new ResponseStatusException(CONFLICT, "INVERSE_PENDING:" + existing.getId());
            }
        }

        // Verificar conexión existente
        if (connectionRepository.existsConnectionBetween(requester, target)) {
            throw new ResponseStatusException(CONFLICT, "Ya están conectados con este usuario");
        }

        // Verificar cooldown por rechazo previo
        if (hasActiveRejectionCooldown(requester, target)) {
            throw new ResponseStatusException(TOO_MANY_REQUESTS, "Debes esperar antes de enviar otra solicitud a este usuario");
        }

        ConnectionRequest request = ConnectionRequest.pending(requester, target);
        try {
            request = requestRepository.saveAndFlush(request);
        } catch (DataIntegrityViolationException e) {
            // Race condition: otro hilo creó la solicitud simultáneamente
            throw new ResponseStatusException(CONFLICT, "Solicitud duplicada, por favor recarga");
        }

        return toDTO(request);
    }

    // ========== ACEPTAR SOLICITUD ==========

    public ConnectionRequestDTO acceptRequest(String userGoogleId, Long requestId) {
        User user = requireActiveUser(userGoogleId);
        ConnectionRequest request = requestRepository.findById(requestId)
                .orElseThrow(() -> new ResponseStatusException(NOT_FOUND, "Solicitud no encontrada"));

        // Solo el destinatario puede aceptar
        if (!request.getToUser().getId().equals(user.getId())) {
            throw new ResponseStatusException(FORBIDDEN, "No autorizado para aceptar esta solicitud");
        }

        if (!request.isPending()) {
            throw new ResponseStatusException(CONFLICT, "La solicitud ya no está pendiente");
        }

        // Verificar bloqueos y estados de cuenta al momento de aceptar
        validateCanConnect(request.getFromUser(), request.getToUser());

        // Crear conexión de forma atómica
        UserConnection connection = UserConnection.between(request.getFromUser(), request.getToUser());
        connectionRepository.save(connection);

        request.accept();
        request = requestRepository.saveAndFlush(request);

        return toDTO(request);
    }

    // ========== RECHAZAR SOLICITUD ==========

    public ConnectionRequestDTO rejectRequest(String userGoogleId, Long requestId) {
        User user = requireActiveUser(userGoogleId);
        ConnectionRequest request = requestRepository.findById(requestId)
                .orElseThrow(() -> new ResponseStatusException(NOT_FOUND, "Solicitud no encontrada"));

        if (!request.getToUser().getId().equals(user.getId())) {
            throw new ResponseStatusException(FORBIDDEN, "No autorizado para rechazar esta solicitud");
        }

        if (!request.isPending()) {
            throw new ResponseStatusException(CONFLICT, "La solicitud ya no está pendiente");
        }

        request.reject();
        request = requestRepository.saveAndFlush(request);

        // Registrar cooldown
        cooldownRepository.save(ConnectionRejectionCooldown.of(request.getFromUser(), user));

        return toDTO(request);
    }

    // ========== CANCELAR SOLICITUD ==========

    public ConnectionRequestDTO cancelRequest(String userGoogleId, Long requestId) {
        User user = requireActiveUser(userGoogleId);
        ConnectionRequest request = requestRepository.findByIdAndFromUser(requestId, user)
                .orElseThrow(() -> new ResponseStatusException(NOT_FOUND, "Solicitud no encontrada o no autorizada"));

        if (!request.isPending()) {
            throw new ResponseStatusException(CONFLICT, "La solicitud ya no se puede cancelar");
        }

        request.cancel();
        request = requestRepository.saveAndFlush(request);

        return toDTO(request);
    }

    // ========== LISTADOS ==========

    @Transactional(readOnly = true)
    public List<ConnectionRequestDTO> getSentRequests(String userGoogleId) {
        User user = requireActiveUser(userGoogleId);
        return requestRepository.findByFromUserAndStatus(user, ConnectionRequestStatus.PENDING).stream()
                .map(this::toDTO).toList();
    }

    @Transactional(readOnly = true)
    public PublicProfileDTO getPublicProfile(String viewerGoogleId, Long profileUserId) {
        User viewer = requireActiveUser(viewerGoogleId);
        User profile = userRepository.findById(profileUserId)
                .orElseThrow(() -> new ResponseStatusException(NOT_FOUND, "Perfil no encontrado"));
        if (!"ACTIVE".equals(profile.getAccountStatus())) {
            throw new ResponseStatusException(NOT_FOUND, "Perfil no encontrado");
        }

        String sql = """
            SELECT u.id, pd.first_name, pd.last_name, pd.career_code,
                   p.campus, p.shift,
                   COALESCE(pd.avatar_url, '') AS avatar_url
            FROM users u
            JOIN personal_data pd ON pd.user_id = u.id
            LEFT JOIN preferences p ON p.user_id = u.id
            WHERE u.id = ?
            """;
        PublicProfileDTO profileData = jdbcTemplate.queryForObject(sql, (rs, rowNum) ->
                new PublicProfileDTO(
                        rs.getLong("id"),
                        fullName(rs.getString("first_name"), rs.getString("last_name")),
                        rs.getString("career_code"),
                        rs.getString("campus"),
                        rs.getString("shift"),
                        rs.getString("avatar_url"),
                        jdbcTemplate.query("""
                                SELECT s.code, s.name, c.state
                                FROM academic_subject_courses c
                                JOIN academic_subjects s
                                  ON s.career_code = c.career_code
                                 AND s.plan_code = c.plan_code
                                 AND s.code = c.subject_code
                                WHERE c.user_id = ?
                                ORDER BY s.name
                                """,
                                (subjectRs, subjectRow) -> new ProfileSubjectDTO(
                                        subjectRs.getString("code"),
                                        subjectRs.getString("name"),
                                        subjectRs.getString("state"),
                                        false),
                                profileUserId),
                        jdbcTemplate.queryForList(
                                "SELECT interest FROM interests WHERE user_id = ? ORDER BY interest",
                                String.class, profileUserId)
                ), profileUserId);

        List<String> viewerSubjects = getUserSubjectCodes(viewer);
        List<ProfileSubjectDTO> subjects = profileData.subjects().stream()
                .map(subject -> new ProfileSubjectDTO(
                        subject.code(), subject.name(), subject.state(), viewerSubjects.contains(subject.code())))
                .toList();
        return new PublicProfileDTO(
                profileData.userId(), profileData.name(), profileData.careerCode(),
                profileData.campus(), profileData.shift(), profileData.avatarUrl(),
                subjects, profileData.interests());
    }

    private static String fullName(String firstName, String lastName) {
        String name = (firstName == null ? "" : firstName) + " " + (lastName == null ? "" : lastName);
        return name.trim().isEmpty() ? "Estudiante" : name.trim();
    }

    @Transactional(readOnly = true)
    public List<ConnectionRequestDTO> getReceivedRequests(String userGoogleId) {
        User user = requireActiveUser(userGoogleId);
        return requestRepository.findByToUserOrderByCreatedAtDesc(user).stream()
                .map(this::toDTO).toList();
    }

    @Transactional(readOnly = true)
    public List<ConnectionRequestDTO> getPendingReceivedRequests(String userGoogleId) {
        User user = requireActiveUser(userGoogleId);
        return requestRepository.findByToUserAndStatus(user, ConnectionRequestStatus.PENDING).stream()
                .map(this::toDTO).toList();
    }

    @Transactional(readOnly = true)
    public List<UserConnectionDTO> getConnections(String userGoogleId) {
        User user = requireActiveUser(userGoogleId);
        return connectionRepository.findByUser(user).stream()
                .map(connection -> toConnectionDTO(user, connection)).toList();
    }

    @Transactional(readOnly = true)
    public ConnectionStatusDTO getConnectionStatus(String userGoogleId, Long otherUserId) {
        User user = requireActiveUser(userGoogleId);
        User other = userRepository.findById(otherUserId)
                .orElseThrow(() -> new ResponseStatusException(NOT_FOUND, "Usuario no encontrado"));

        if (user.getId().equals(other.getId())) {
            return new ConnectionStatusDTO("SELF", null, null, null);
        }

        // Verificar conexión
        if (connectionRepository.existsConnectionBetween(user, other)) {
            return new ConnectionStatusDTO("CONNECTED", null, null, null);
        }

        // Verificar bloqueo
        if (blockRepository.findBlockBetween(user, other).isPresent()) {
            return new ConnectionStatusDTO("BLOCKED", null, null, null);
        }

        // Verificar solicitudes pendientes
        Optional<ConnectionRequest> sent = requestRepository.findByFromUserAndToUserAndStatus(user, other, ConnectionRequestStatus.PENDING);
        if (sent.isPresent()) {
            return new ConnectionStatusDTO("PENDING_SENT", sent.get().getId(), sent.get().getStatus().name(), sent.get().getCreatedAt());
        }

        Optional<ConnectionRequest> received = requestRepository.findByFromUserAndToUserAndStatus(other, user, ConnectionRequestStatus.PENDING);
        if (received.isPresent()) {
            return new ConnectionStatusDTO("PENDING_RECEIVED", received.get().getId(), received.get().getStatus().name(), received.get().getCreatedAt());
        }

        // Verificar cooldown por rechazo
        if (hasActiveRejectionCooldown(user, other)) {
            return new ConnectionStatusDTO("COOLDOWN", null, null, null);
        }

        return new ConnectionStatusDTO("NONE", null, null, null);
    }

    // ========== MATCHES SUGERIDOS ==========

    @Transactional(readOnly = true)
    public List<SuggestedMatchDTO> getSuggestedMatches(String userGoogleId, int limit) {
        User user = requireActiveUser(userGoogleId);
        Integer subjectCount = jdbcTemplate.queryForObject("""
                SELECT COUNT(*) FROM academic_subject_courses
                WHERE user_id = ? AND state IN ('IN_PROGRESS', 'COMPLETED')
                """, Integer.class, user.getId());

        if (subjectCount != null && subjectCount == 0) {
            return getSuggestionsForUsersWithoutSubjects(user, limit);
        }

        String sql = """
            SELECT u.id, pd.first_name, pd.last_name,
                   COUNT(DISTINCT asc2.subject_code) AS common_count,
                   SUM(CASE
                       WHEN asc2.state = 'IN_PROGRESS' AND mine.state = 'IN_PROGRESS' THEN 3
                       ELSE 1
                   END) AS match_score
            FROM users u
            JOIN personal_data pd ON pd.user_id = u.id
            JOIN academic_subject_courses asc2
              ON asc2.user_id = u.id
             AND asc2.state IN ('IN_PROGRESS', 'COMPLETED')
            JOIN academic_subject_courses mine
              ON mine.user_id = ?
             AND mine.subject_code = asc2.subject_code
             AND mine.state IN ('IN_PROGRESS', 'COMPLETED')
            WHERE u.id <> ?
              AND u.account_status = 'ACTIVE'
              AND NOT EXISTS (
                  SELECT 1 FROM user_blocks ub 
                  WHERE (ub.blocker_id = ? AND ub.blocked_id = u.id)
                     OR (ub.blocker_id = u.id AND ub.blocked_id = ?)
              )
              AND NOT EXISTS (
                  SELECT 1 FROM user_connections uc 
                  WHERE (uc.user_a_id = ? AND uc.user_b_id = u.id)
                     OR (uc.user_a_id = u.id AND uc.user_b_id = ?)
              )
              AND NOT EXISTS (
                  SELECT 1 FROM connection_requests cr
                  WHERE cr.status = 'PENDING'
                    AND ((cr.from_user_id = ? AND cr.to_user_id = u.id)
                      OR (cr.from_user_id = u.id AND cr.to_user_id = ?))
              )
            GROUP BY u.id, pd.first_name, pd.last_name
            ORDER BY match_score DESC, common_count DESC, u.id
            LIMIT ?
            """;

        return jdbcTemplate.query(sql, (rs, rowNum) -> {
            String firstName = rs.getString("first_name");
            String lastName = rs.getString("last_name");
            String name = (firstName != null ? firstName : "") + (lastName != null ? " " + lastName : "");
            if (name.trim().isEmpty()) name = "Estudiante";
            return new SuggestedMatchDTO(
                rs.getLong("id"),
                name.trim(),
                rs.getInt("common_count") + " materias en común",
                rs.getInt("common_count")
            );
        }, user.getId(), user.getId(), user.getId(), user.getId(), user.getId(), user.getId(), user.getId(), user.getId(), limit);
    }

    private List<SuggestedMatchDTO> getSuggestionsForUsersWithoutSubjects(User user, int limit) {
        String careerCode = jdbcTemplate.queryForObject("""
                SELECT career_code FROM personal_data WHERE user_id = ?
                """, String.class, user.getId());
        String sql = """
            SELECT u.id, pd.first_name, pd.last_name,
                   CASE WHEN pd.career_code = ? THEN 1 ELSE 0 END AS career_match
            FROM users u
            JOIN personal_data pd ON pd.user_id = u.id
            WHERE u.id <> ?
              AND u.account_status = 'ACTIVE'
              AND NOT EXISTS (
                  SELECT 1 FROM academic_subject_courses asc2
                  WHERE asc2.user_id = u.id
                    AND asc2.state IN ('IN_PROGRESS', 'COMPLETED')
              )
              AND NOT EXISTS (
                  SELECT 1 FROM user_blocks ub
                  WHERE (ub.blocker_id = ? AND ub.blocked_id = u.id)
                     OR (ub.blocker_id = u.id AND ub.blocked_id = ?)
              )
              AND NOT EXISTS (
                  SELECT 1 FROM user_connections uc
                  WHERE (uc.user_a_id = ? AND uc.user_b_id = u.id)
                     OR (uc.user_a_id = u.id AND uc.user_b_id = ?)
              )
              AND NOT EXISTS (
                  SELECT 1 FROM connection_requests cr
                  WHERE cr.status = 'PENDING'
                    AND ((cr.from_user_id = ? AND cr.to_user_id = u.id)
                      OR (cr.from_user_id = u.id AND cr.to_user_id = ?))
              )
            ORDER BY career_match DESC, u.id
            LIMIT ?
            """;

        return jdbcTemplate.query(sql, (rs, rowNum) -> {
            String firstName = rs.getString("first_name");
            String lastName = rs.getString("last_name");
            String name = (firstName != null ? firstName : "") + (lastName != null ? " " + lastName : "");
            if (name.trim().isEmpty()) name = "Estudiante";
            return new SuggestedMatchDTO(rs.getLong("id"), name.trim(), "Sin materias registradas", 0);
        }, careerCode, user.getId(), user.getId(), user.getId(), user.getId(), user.getId(),
                user.getId(), user.getId(), limit);
    }

    // ========== VALIDACIONES ==========

    private void validateCanRequest(User requester, User target) {
        if (requester.getId().equals(target.getId())) {
            throw new ResponseStatusException(BAD_REQUEST, "No puedes enviarte una solicitud a ti mismo");
        }
        if (!target.getAccountStatus().equals("ACTIVE")) {
            throw new ResponseStatusException(FORBIDDEN, "El usuario destino no puede recibir solicitudes");
        }
        if (blockRepository.findBlockBetween(requester, target).isPresent()) {
            throw new ResponseStatusException(FORBIDDEN, "Existe un bloqueo entre ambos usuarios");
        }
    }

    private void validateCanConnect(User user1, User user2) {
        if (!user1.getAccountStatus().equals("ACTIVE") || !user2.getAccountStatus().equals("ACTIVE")) {
            throw new ResponseStatusException(CONFLICT, "Uno de los usuarios ya no tiene cuenta activa");
        }
        if (blockRepository.findBlockBetween(user1, user2).isPresent()) {
            throw new ResponseStatusException(CONFLICT, "Existe un bloqueo entre ambos usuarios");
        }
    }

    private boolean hasActiveRejectionCooldown(User requester, User target) {
        if (rejectionCooldownHours <= 0) return false;
        OffsetDateTime cutoff = OffsetDateTime.now().minusHours(rejectionCooldownHours);
        return cooldownRepository.findActiveCooldown(requester, target, cutoff).isPresent();
    }

    private User requireActiveUser(String googleId) {
        User user = userRepository.findByGoogleId(googleId)
                .orElseThrow(() -> new ResponseStatusException(UNAUTHORIZED, "No hay una sesión activa"));
        if (!user.getAccountStatus().equals("ACTIVE")) {
            throw new ResponseStatusException(FORBIDDEN, "Tu cuenta no está activa");
        }
        return user;
    }

    // ========== HELPER METHODS ==========

    private List<String> getUserSubjectCodes(User user) {
        return jdbcTemplate.queryForList("""
            SELECT subject_code FROM academic_subject_courses
            WHERE user_id = ? AND state IN ('IN_PROGRESS', 'COMPLETED')
            """, String.class, user.getId());
    }

    // ========== DTOs ==========

    private ConnectionRequestDTO toDTO(ConnectionRequest request) {
        return new ConnectionRequestDTO(
                request.getId(),
                request.getFromUser().getId(),
                request.getFromUser().getPersonalData() != null
                        ? request.getFromUser().getPersonalData().getFirstName() + " " + request.getFromUser().getPersonalData().getLastName()
                        : "Usuario",
                request.getToUser().getId(),
                request.getToUser().getPersonalData() != null
                        ? request.getToUser().getPersonalData().getFirstName() + " " + request.getToUser().getPersonalData().getLastName()
                        : "Usuario",
                request.getStatus().name(),
                request.getCreatedAt(),
                request.getResolvedAt()
        );
    }

    private UserConnectionDTO toConnectionDTO(User user, UserConnection conn) {
        User other = conn.getUserA().getId().equals(user.getId()) ? conn.getUserB() : conn.getUserA();
        String name = other.getPersonalData() == null
                ? "Usuario"
                : ((other.getPersonalData().getFirstName() == null ? "" : other.getPersonalData().getFirstName())
                    + " " + (other.getPersonalData().getLastName() == null ? "" : other.getPersonalData().getLastName())).trim();
        return new UserConnectionDTO(conn.getId(), other.getId(), name.isEmpty() ? "Usuario" : name, conn.getCreatedAt());
    }

    public record ConnectionRequestDTO(
            Long id,
            Long fromUserId,
            String fromUserName,
            Long toUserId,
            String toUserName,
            String status,
            OffsetDateTime createdAt,
            OffsetDateTime resolvedAt
    ) {}

    public record UserConnectionDTO(
            Long id,
            Long userId,
            String userName,
            OffsetDateTime createdAt
    ) {}

    public record ConnectionStatusDTO(
            String status,           // NONE, PENDING_SENT, PENDING_RECEIVED, CONNECTED, BLOCKED, COOLDOWN, SELF
            Long requestId,
            String requestStatus,
            OffsetDateTime requestCreatedAt
    ) {}

    public record SuggestedMatchDTO(
            Long userId,
            String name,
            String reason,
            int commonSubjects
    ) {}

    public record PublicProfileDTO(
            Long userId,
            String name,
            String careerCode,
            String campus,
            String shift,
            String avatarUrl,
            List<ProfileSubjectDTO> subjects,
            List<String> interests
    ) {}

    public record ProfileSubjectDTO(
            String code,
            String name,
            String state,
            boolean common
    ) {}
}