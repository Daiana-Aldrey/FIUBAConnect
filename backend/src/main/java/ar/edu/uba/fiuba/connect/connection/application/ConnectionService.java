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
import ar.edu.uba.fiuba.connect.notification.application.NotificationService;
import ar.edu.uba.fiuba.connect.notification.domain.NotificationType;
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
    private final NotificationService notificationService;

    private final int rejectionCooldownHours;

    public ConnectionService(UserRepository userRepository,
                             ConnectionRequestRepository requestRepository,
                             UserConnectionRepository connectionRepository,
                             UserBlockRepository blockRepository,
                             ConnectionRejectionCooldownRepository cooldownRepository,
                             JdbcTemplate jdbcTemplate,
                              NotificationService notificationService,
                             @Value("${app.connection.rejection-cooldown-hours:24}") int rejectionCooldownHours) {
        this.userRepository = userRepository;
        this.requestRepository = requestRepository;
        this.connectionRepository = connectionRepository;
        this.blockRepository = blockRepository;
        this.cooldownRepository = cooldownRepository;
        this.jdbcTemplate = jdbcTemplate;
        this.notificationService = notificationService;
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

        notificationService.notifyUser(
                target,
                NotificationType.CONNECTION_REQUEST,
                "Nueva solicitud de conexión",
                "Recibiste una solicitud de conexión de otro estudiante.",
                "/conexiones",
                requester,
                "connection_request_" + request.getId(),
                null,
                null
        );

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

        notificationService.notifyUser(
                request.getFromUser(),
                NotificationType.CONNECTION_ACCEPTED,
                "Solicitud de conexión aceptada",
                "Tu solicitud de conexión fue aceptada.",
                "/conexiones",
                user,
                "connection_request_accepted_" + request.getId(),
                null,
                null
        );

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

    // ========== DESCONECTAR ==========

    /**
     * Quita la conexión establecida entre ambos usuarios. Es simétrico: lo puede hacer cualquiera de los dos.
     * La solicitud original queda aceptada (no bloquea una nueva) y el historial de chat se conserva en solo lectura.
     */
    public void disconnect(String userGoogleId, Long otherUserId) {
        User user = requireActiveUser(userGoogleId);
        if (otherUserId == null) {
            throw new ResponseStatusException(BAD_REQUEST, "Falta el usuario a desconectar");
        }
        if (user.getId().equals(otherUserId)) {
            throw new ResponseStatusException(BAD_REQUEST, "No puedes desconectarte de ti mismo");
        }
        User other = userRepository.findById(otherUserId)
                .orElseThrow(() -> new ResponseStatusException(NOT_FOUND, "Usuario no encontrado"));

        UserConnection connection = connectionRepository.findConnectionBetween(user, other)
                .orElseThrow(() -> new ResponseStatusException(NOT_FOUND, "No estás conectado con este usuario"));
        connectionRepository.delete(connection);
        connectionRepository.flush();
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
            SELECT u.id, pd.first_name, pd.last_name, pd.career_code, pd.padron, pd.institutional_email,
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
                        rs.getString("padron"),
                        rs.getString("institutional_email"),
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
        boolean connected = connectionRepository.existsConnectionBetween(viewer, profile);
        return new PublicProfileDTO(
                profileData.userId(), profileData.name(), profileData.careerCode(),
                profileData.campus(), profileData.shift(), profileData.avatarUrl(),
                connected ? profileData.padron() : null,
                connected ? profileData.institutionalEmail() : null,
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

        String sql = """
            WITH my_subjects AS (
                SELECT DISTINCT subject_code, state
                FROM academic_subject_courses
                WHERE user_id = ? AND state IN ('IN_PROGRESS', 'COMPLETED')
            ),
            my_interests AS (
                SELECT DISTINCT interest
                FROM interests
                WHERE user_id = ?
            ),
            my_pref AS (
                SELECT campus, shift
                FROM preferences
                WHERE user_id = ?
            ),
            candidate_subjects AS (
                SELECT c.user_id,
                       COUNT(DISTINCT c.subject_code) AS common_subjects_count,
                       SUM(CASE WHEN c.state = 'IN_PROGRESS' AND ms.state = 'IN_PROGRESS' THEN 10 ELSE 4 END) AS subjects_score
                FROM academic_subject_courses c
                JOIN my_subjects ms ON ms.subject_code = c.subject_code
                WHERE c.state IN ('IN_PROGRESS', 'COMPLETED')
                GROUP BY c.user_id
            ),
            candidate_interests AS (
                SELECT ci.user_id,
                       COUNT(DISTINCT ci.interest) AS common_interests_count,
                       STRING_AGG(DISTINCT ci.interest, ',' ORDER BY ci.interest) AS shared_interests
                FROM interests ci
                JOIN my_interests mi ON mi.interest = ci.interest
                GROUP BY ci.user_id
            )
            SELECT u.id,
                   pd.first_name,
                   pd.last_name, pd.avatar_url,
                   COALESCE(cs.common_subjects_count, 0) AS common_subjects,
                   COALESCE(ci.common_interests_count, 0) AS common_interests,
                   COALESCE(ci.shared_interests, '') AS shared_interests,
                   (cp.campus IS NOT NULL AND mp.campus IS NOT NULL AND cp.campus = mp.campus) AS same_campus,
                   (cp.shift IS NOT NULL AND mp.shift IS NOT NULL AND cp.shift = mp.shift) AS same_shift,
                   cp.campus AS candidate_campus,
                   cp.shift AS candidate_shift,
                   (COALESCE(cs.subjects_score, 0)
                    + (COALESCE(ci.common_interests_count, 0) * 3)
                    + CASE WHEN cp.campus IS NOT NULL AND mp.campus IS NOT NULL AND cp.campus = mp.campus THEN 2 ELSE 0 END
                    + CASE WHEN cp.shift IS NOT NULL AND mp.shift IS NOT NULL AND cp.shift = mp.shift THEN 2 ELSE 0 END
                   ) AS total_score
            FROM users u
            JOIN personal_data pd ON pd.user_id = u.id
            LEFT JOIN preferences cp ON cp.user_id = u.id
            LEFT JOIN my_pref mp ON true
            LEFT JOIN candidate_subjects cs ON cs.user_id = u.id
            LEFT JOIN candidate_interests ci ON ci.user_id = u.id
            WHERE u.id <> ?
              AND u.account_status = 'ACTIVE'
              -- Filtro anidado: DEBE haber afinidad de materias o intereses. Sede y turno no califican solos.
              AND (COALESCE(cs.common_subjects_count, 0) > 0 OR COALESCE(ci.common_interests_count, 0) > 0)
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
            ORDER BY total_score DESC, common_subjects DESC, common_interests DESC, same_campus DESC, same_shift DESC, u.id
            LIMIT ?
            """;

        List<SuggestedMatchDTO> matches = jdbcTemplate.query(sql, (rs, rowNum) -> {
            String firstName = rs.getString("first_name");
            String lastName = rs.getString("last_name");
            String name = (firstName != null ? firstName : "") + (lastName != null ? " " + lastName : "");
            if (name.trim().isEmpty()) name = "Estudiante";

            int commonSubjects = rs.getInt("common_subjects");
            int commonInterests = rs.getInt("common_interests");
            String sharedInterestsRaw = rs.getString("shared_interests");
            List<String> sharedInterests = (sharedInterestsRaw != null && !sharedInterestsRaw.isBlank())
                    ? List.of(sharedInterestsRaw.split(","))
                    : List.of();

            boolean sameCampus = Boolean.TRUE.equals(rs.getObject("same_campus", Boolean.class));
            boolean sameShift = Boolean.TRUE.equals(rs.getObject("same_shift", Boolean.class));
            String candidateCampus = rs.getString("candidate_campus");
            String candidateShift = rs.getString("candidate_shift");
            int totalScore = rs.getInt("total_score");

            return new SuggestedMatchDTO(
                    rs.getLong("id"),
                    name.trim(),
                    buildMatchReason(commonSubjects, commonInterests, sameCampus, sameShift),
                    commonSubjects,
                    commonInterests,
                    sharedInterests,
                    sameCampus,
                    sameShift,
                    candidateCampus,
                    candidateShift,
                    totalScore,
                    "NONE",
                    rs.getString("avatar_url")
            );
        }, user.getId(), user.getId(), user.getId(), user.getId(), user.getId(), user.getId(), user.getId(), user.getId(), user.getId(), user.getId(), limit);

        if (matches.isEmpty()) {
            matches = getSuggestionsForUsersWithoutSubjects(user, limit);
        }
        return withCooldownStatus(user, matches);
    }

    /**
     * Marca en una sola consulta las sugerencias bloqueadas por un rechazo reciente,
     * para que el frontend no tenga que pedir el estado de conexión de cada perfil (N+1).
     */
    private List<SuggestedMatchDTO> withCooldownStatus(User user, List<SuggestedMatchDTO> matches) {
        if (matches.isEmpty() || rejectionCooldownHours <= 0) return matches;
        List<Long> ids = matches.stream().map(SuggestedMatchDTO::userId).toList();
        String placeholders = String.join(",", java.util.Collections.nCopies(ids.size(), "?"));
        List<Object> params = new java.util.ArrayList<>();
        params.add(user.getId());
        params.add(OffsetDateTime.now().minusHours(rejectionCooldownHours));
        params.addAll(ids);
        java.util.Set<Long> cooling = new java.util.HashSet<>(jdbcTemplate.queryForList(
                "SELECT target_id FROM connection_rejection_cooldowns WHERE requester_id = ? AND rejected_at > ? AND target_id IN (" + placeholders + ")",
                Long.class, params.toArray()));
        if (cooling.isEmpty()) return matches;
        return matches.stream().map(m -> cooling.contains(m.userId()) ? m.withConnectionStatus("COOLDOWN") : m).toList();
    }

    static String buildMatchReason(int commonSubjects, int commonInterests, boolean sameCampus, boolean sameShift) {
        if (commonSubjects > 0 && commonInterests > 0) {
            String sLabel = commonSubjects == 1 ? "1 materia" : commonSubjects + " materias";
            String iLabel = commonInterests == 1 ? "1 interés" : commonInterests + " intereses";
            return sLabel + " y " + iLabel + " en común";
        } else if (commonSubjects > 0) {
            return commonSubjects == 1 ? "1 materia en común" : commonSubjects + " materias en común";
        } else if (commonInterests > 0) {
            return commonInterests == 1 ? "1 interés en común" : commonInterests + " intereses en común";
        } else if (sameCampus && sameShift) {
            return "Misma sede y turno";
        } else if (sameCampus) {
            return "Misma sede";
        } else if (sameShift) {
            return "Mismo turno";
        } else {
            return "Sugerencia por carrera";
        }
    }

    private List<SuggestedMatchDTO> getSuggestionsForUsersWithoutSubjects(User user, int limit) {
        String careerCode = jdbcTemplate.queryForObject("""
                SELECT career_code FROM personal_data WHERE user_id = ?
                """, String.class, user.getId());
        String sql = """
            SELECT u.id, pd.first_name, pd.last_name, pd.avatar_url,
                   cp.campus AS candidate_campus, cp.shift AS candidate_shift,
                   (cp.campus IS NOT NULL AND mp.campus IS NOT NULL AND cp.campus = mp.campus) AS same_campus,
                   (cp.shift IS NOT NULL AND mp.shift IS NOT NULL AND cp.shift = mp.shift) AS same_shift,
                   (CASE WHEN pd.career_code = ? THEN 5 ELSE 1 END
                    + CASE WHEN cp.campus IS NOT NULL AND mp.campus IS NOT NULL AND cp.campus = mp.campus THEN 2 ELSE 0 END
                    + CASE WHEN cp.shift IS NOT NULL AND mp.shift IS NOT NULL AND cp.shift = mp.shift THEN 2 ELSE 0 END
                   ) AS fallback_score
            FROM users u
            JOIN personal_data pd ON pd.user_id = u.id
            LEFT JOIN preferences cp ON cp.user_id = u.id
            LEFT JOIN preferences mp ON mp.user_id = ?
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
            ORDER BY fallback_score DESC, same_campus DESC, same_shift DESC, u.id
            LIMIT ?
            """;

        return jdbcTemplate.query(sql, (rs, rowNum) -> {
            String firstName = rs.getString("first_name");
            String lastName = rs.getString("last_name");
            String name = (firstName != null ? firstName : "") + (lastName != null ? " " + lastName : "");
            if (name.trim().isEmpty()) name = "Estudiante";

            boolean sameCampus = Boolean.TRUE.equals(rs.getObject("same_campus", Boolean.class));
            boolean sameShift = Boolean.TRUE.equals(rs.getObject("same_shift", Boolean.class));
            String candidateCampus = rs.getString("candidate_campus");
            String candidateShift = rs.getString("candidate_shift");
            int fallbackScore = rs.getInt("fallback_score");

            String reason = "Sugerencia por carrera";
            if (sameCampus && sameShift) {
                reason = "Misma carrera, sede y turno";
            } else if (sameCampus) {
                reason = "Misma carrera y sede";
            } else if (sameShift) {
                reason = "Misma carrera y turno";
            }

            return new SuggestedMatchDTO(
                    rs.getLong("id"),
                    name.trim(),
                    reason,
                    0,
                    0,
                    List.of(),
                    sameCampus,
                    sameShift,
                    candidateCampus,
                    candidateShift,
                    fallbackScore,
                    "NONE",
                    rs.getString("avatar_url")
            );
        }, careerCode, user.getId(), user.getId(), user.getId(), user.getId(), user.getId(), user.getId(),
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
                avatarUrlOf(request.getFromUser()),
                avatarUrlOf(request.getToUser()),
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
        return new UserConnectionDTO(conn.getId(), other.getId(), name.isEmpty() ? "Usuario" : name, avatarUrlOf(other), conn.getCreatedAt());
    }

    private String avatarUrlOf(User user) {
        return user.getPersonalData() == null ? null : user.getPersonalData().getAvatarUrl();
    }

    public record ConnectionRequestDTO(
            Long id,
            Long fromUserId,
            String fromUserName,
            Long toUserId,
            String toUserName,
            String fromUserAvatarUrl,
            String toUserAvatarUrl,
            String status,
            OffsetDateTime createdAt,
            OffsetDateTime resolvedAt
    ) {}

    public record UserConnectionDTO(
            Long id,
            Long userId,
            String userName,
            String avatarUrl,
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
            int commonSubjects,
            int commonInterests,
            List<String> sharedInterests,
            boolean sameCampus,
            boolean sameShift,
            String campus,
            String shift,
            int matchScore,
            String connectionStatus, // NONE o COOLDOWN: las sugerencias ya excluyen conectados, bloqueados y pendientes
            String avatarUrl
    ) {
        public SuggestedMatchDTO(Long userId, String name, String reason, int commonSubjects, int commonInterests, List<String> sharedInterests, boolean sameCampus, boolean sameShift, String campus, String shift, int matchScore, String connectionStatus) {
            this(userId, name, reason, commonSubjects, commonInterests, sharedInterests, sameCampus, sameShift, campus, shift, matchScore, connectionStatus, null);
        }

        public SuggestedMatchDTO(Long userId, String name, String reason, int commonSubjects, int commonInterests, List<String> sharedInterests, boolean sameCampus, boolean sameShift, String campus, String shift, int matchScore) {
            this(userId, name, reason, commonSubjects, commonInterests, sharedInterests, sameCampus, sameShift, campus, shift, matchScore, "NONE", null);
        }

        public SuggestedMatchDTO(Long userId, String name, String reason, int commonSubjects, int commonInterests, List<String> sharedInterests, boolean sameCampus, boolean sameShift, String campus, String shift) {
            this(userId, name, reason, commonSubjects, commonInterests, sharedInterests, sameCampus, sameShift, campus, shift, 0);
        }

        SuggestedMatchDTO withConnectionStatus(String status) {
            return new SuggestedMatchDTO(userId, name, reason, commonSubjects, commonInterests, sharedInterests, sameCampus, sameShift, campus, shift, matchScore, status, avatarUrl);
        }

        public SuggestedMatchDTO(Long userId, String name, String reason, int commonSubjects, int commonInterests, List<String> sharedInterests) {
            this(userId, name, reason, commonSubjects, commonInterests, sharedInterests, false, false, null, null, 0);
        }

        public SuggestedMatchDTO(Long userId, String name, String reason, int commonSubjects) {
            this(userId, name, reason, commonSubjects, 0, List.of(), false, false, null, null, 0);
        }
    }

    public record PublicProfileDTO(
            Long userId,
            String name,
            String careerCode,
            String campus,
            String shift,
            String avatarUrl,
            String padron,
            String institutionalEmail,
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