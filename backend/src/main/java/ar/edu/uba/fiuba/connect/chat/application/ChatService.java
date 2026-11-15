package ar.edu.uba.fiuba.connect.chat.application;

import ar.edu.uba.fiuba.connect.chat.api.ChatDtos;
import ar.edu.uba.fiuba.connect.chat.domain.Conversation;
import ar.edu.uba.fiuba.connect.chat.domain.Message;
import ar.edu.uba.fiuba.connect.chat.infrastructure.ConversationRepository;
import ar.edu.uba.fiuba.connect.chat.infrastructure.MessageRepository;
import ar.edu.uba.fiuba.connect.connection.infrastructure.UserBlockRepository;
import ar.edu.uba.fiuba.connect.connection.infrastructure.UserConnectionRepository;
import ar.edu.uba.fiuba.connect.notification.application.NotificationService;
import ar.edu.uba.fiuba.connect.notification.domain.NotificationType;
import ar.edu.uba.fiuba.connect.user.domain.PersonalData;
import ar.edu.uba.fiuba.connect.user.domain.User;
import ar.edu.uba.fiuba.connect.user.infrastructure.PersonalDataRepository;
import ar.edu.uba.fiuba.connect.user.infrastructure.UserRepository;
import org.jsoup.Jsoup;
import org.jsoup.safety.Safelist;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;

@Service
@Transactional
public class ChatService {

    public static final int MAX_MESSAGE_LENGTH = 2000;

    private final ConversationRepository conversationRepository;
    private final MessageRepository messageRepository;
    private final UserConnectionRepository connectionRepository;
    private final UserBlockRepository blockRepository;
    private final UserRepository userRepository;
    private final PersonalDataRepository personalDataRepository;
    private final NotificationService notificationService;
    private final JdbcTemplate jdbcTemplate;

    public ChatService(
            ConversationRepository conversationRepository,
            MessageRepository messageRepository,
            UserConnectionRepository connectionRepository,
            UserBlockRepository blockRepository,
            UserRepository userRepository,
            PersonalDataRepository personalDataRepository,
            NotificationService notificationService,
            JdbcTemplate jdbcTemplate
    ) {
        this.conversationRepository = conversationRepository;
        this.messageRepository = messageRepository;
        this.connectionRepository = connectionRepository;
        this.blockRepository = blockRepository;
        this.userRepository = userRepository;
        this.personalDataRepository = personalDataRepository;
        this.notificationService = notificationService;
        this.jdbcTemplate = jdbcTemplate;
    }

    public List<ChatDtos.ConversationSummaryDto> getConversations(String userGoogleId) {
        User currentUser = requireActiveUser(userGoogleId);
        List<Conversation> conversations = conversationRepository.findByUser(currentUser);
        if (conversations.isEmpty()) {
            ensureDemoConversations(currentUser);
            conversations = conversationRepository.findByUser(currentUser);
        }
        return conversations.stream()
                .map(conv -> toSummaryDto(conv, currentUser))
                .toList();
    }

    public ChatDtos.ConversationSummaryDto getOrCreateConversation(
            String userGoogleId,
            Long targetUserId,
            String contextLabel
    ) {
        User currentUser = requireActiveUser(userGoogleId);
        if (currentUser.getId().equals(targetUserId)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "No puedes iniciar una conversación contigo mismo");
        }

        User targetUser = userRepository.findById(targetUserId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Usuario destino no encontrado"));

        Optional<Conversation> existing = conversationRepository.findConversationBetween(currentUser, targetUser);
        if (existing.isPresent()) {
            return toSummaryDto(existing.get(), currentUser);
        }

        // Si no existe, validar conexión activa obligatoria
        validateActiveConnection(currentUser, targetUser);

        String effectiveContextLabel = (contextLabel != null && !contextLabel.isBlank())
                ? contextLabel.trim()
                : "MATCH 1X1";

        Conversation newConv = Conversation.between(currentUser, targetUser, effectiveContextLabel);
        try {
            newConv = conversationRepository.saveAndFlush(newConv);
        } catch (org.springframework.dao.DataIntegrityViolationException e) {
            existing = conversationRepository.findConversationBetween(currentUser, targetUser);
            if (existing.isPresent()) {
                return toSummaryDto(existing.get(), currentUser);
            }
            throw e;
        }
        return toSummaryDto(newConv, currentUser);
    }

    @Transactional(readOnly = true)
    public ChatDtos.ConversationSummaryDto getConversation(String userGoogleId, Long conversationId) {
        User currentUser = requireActiveUser(userGoogleId);
        Conversation conv = getConversationOrThrow(conversationId, currentUser);
        return toSummaryDto(conv, currentUser);
    }

    @Transactional(readOnly = true)
    public ChatDtos.MessagesPageDto getMessages(
            String userGoogleId,
            Long conversationId,
            Long beforeId,
            int limit
    ) {
        User currentUser = requireActiveUser(userGoogleId);
        Conversation conv = getConversationOrThrow(conversationId, currentUser);

        int pageSize = Math.min(100, Math.max(1, limit));
        List<Message> raw = messageRepository.findMessagesBefore(
                conversationId,
                beforeId,
                PageRequest.of(0, pageSize + 1)
        );

        boolean hasMore = raw.size() > pageSize;
        List<Message> pageMessages = hasMore ? raw.subList(0, pageSize) : raw;

        // Invertir para devolver en orden cronológico (antiguo a reciente)
        List<Message> ordered = new ArrayList<>(pageMessages);
        Collections.reverse(ordered);

        Long oldestId = ordered.isEmpty() ? null : ordered.get(0).getId();

        User otherUser = conv.getOtherUser(currentUser);
        boolean canReply = isConnectionActive(currentUser, otherUser);
        String connectionStatus = canReply ? "ACTIVE" : "INACTIVE";

        List<ChatDtos.MessageDto> dtos = ordered.stream()
                .map(m -> toMessageDto(m, currentUser))
                .toList();

        return new ChatDtos.MessagesPageDto(dtos, hasMore, oldestId, connectionStatus, canReply);
    }

    public ChatDtos.MessageDto sendMessage(String userGoogleId, Long conversationId, String content) {
        User currentUser = requireActiveUser(userGoogleId);
        Conversation conv = getConversationOrThrow(conversationId, currentUser);

        User targetUser = conv.getOtherUser(currentUser);

        // Control de Acceso y Estado de la Conexión estricto
        validateActiveConnection(currentUser, targetUser);

        if (content == null || content.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "El contenido del mensaje no puede estar vacío");
        }

        if (content.length() > MAX_MESSAGE_LENGTH) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "El mensaje excede el límite máximo de " + MAX_MESSAGE_LENGTH + " caracteres"
            );
        }

        // Sanitización contra XSS usando Jsoup
        String sanitized = Jsoup.clean(content.trim(), Safelist.none());
        if (sanitized.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "El mensaje contiene contenido inválido");
        }

        Message message = Message.create(conv, currentUser, sanitized);
        message = messageRepository.save(message);

        conv.updateLastMessage(sanitized, message.getCreatedAt());
        conversationRepository.save(conv);

        // Notificar al destinatario
        String senderName = getUserDisplayName(currentUser);
        String snippet = sanitized.length() > 80 ? sanitized.substring(0, 77) + "..." : sanitized;

        notificationService.notifyUser(
                targetUser,
                NotificationType.NEW_MESSAGE,
                "Nuevo mensaje de " + senderName,
                snippet,
                "/conexiones/chat/" + conv.getId(),
                currentUser,
                "chat_msg_" + message.getId(),
                null,
                null
        );

        return toMessageDto(message, currentUser);
    }

    public ChatDtos.MarkAsReadResponse markAsRead(String userGoogleId, Long conversationId) {
        User currentUser = requireActiveUser(userGoogleId);
        Conversation conv = getConversationOrThrow(conversationId, currentUser);
        int updated = messageRepository.markConversationMessagesAsRead(
                conv.getId(),
                currentUser.getId(),
                OffsetDateTime.now(ZoneOffset.UTC)
        );
        return new ChatDtos.MarkAsReadResponse(updated);
    }

    // ========== VALIDACIONES Y HELPERS DE CONEXIÓN ==========

    private void validateActiveConnection(User userA, User userB) {
        if (!userA.getAccountStatus().equals("ACTIVE") || !userB.getAccountStatus().equals("ACTIVE")) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Uno de los usuarios no tiene la cuenta activa");
        }
        if (blockRepository.findBlockBetween(userA, userB).isPresent()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Existe un bloqueo entre ambos usuarios");
        }
        if (!connectionRepository.existsConnectionBetween(userA, userB)) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "No puedes comunicarte con este usuario porque no tienen una conexión activa"
            );
        }
    }

    private boolean isConnectionActive(User userA, User userB) {
        if (!"ACTIVE".equals(userA.getAccountStatus()) || !"ACTIVE".equals(userB.getAccountStatus())) {
            return false;
        }
        if (blockRepository.findBlockBetween(userA, userB).isPresent()) {
            return false;
        }
        return connectionRepository.existsConnectionBetween(userA, userB);
    }

    private Conversation getConversationOrThrow(Long conversationId, User user) {
        Conversation conv = conversationRepository.findById(conversationId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Conversación no encontrada"));
        if (!conv.involves(user)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "No tienes acceso a esta conversación");
        }
        return conv;
    }

    private User requireActiveUser(String googleId) {
        User user = userRepository.findByGoogleId(googleId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "No hay una sesión activa"));
        if (!"ACTIVE".equals(user.getAccountStatus())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Tu cuenta no está activa");
        }
        return user;
    }

    private String getUserDisplayName(User user) {
        Optional<PersonalData> pd = personalDataRepository.findByUserId(user.getId());
        if (pd.isPresent()) {
            String first = pd.get().getFirstName();
            String last = pd.get().getLastName();
            String full = ((first != null ? first : "") + " " + (last != null ? last : "")).trim();
            if (!full.isEmpty()) return full;
        }
        return "Estudiante";
    }

    private ChatDtos.ConversationSummaryDto toSummaryDto(Conversation conv, User currentUser) {
        User other = conv.getOtherUser(currentUser);
        boolean active = isConnectionActive(currentUser, other);

        ConnectionOrigin origin = resolveConnectionOrigin(currentUser, other, conv.getContextLabel());
        ChatDtos.OtherUserDto otherDto = buildOtherUserDto(other, origin.subtitleDetail());

        ChatDtos.LastMessageDto lastMsgDto = null;
        if (conv.getLastMessageText() != null) {
            lastMsgDto = new ChatDtos.LastMessageDto(
                    conv.getLastMessageText(),
                    conv.getLastMessageAt(),
                    false // isMine se calcula en detalle de mensajes
            );
        }

        int unreadCount = messageRepository.countUnreadInConversation(conv.getId(), currentUser.getId());

        String badge;
        if (active) {
            badge = "CONEXIÓN ACTIVA - " + origin.badgeLabel();
        } else {
            badge = "CONEXIÓN INACTIVA";
        }

        return new ChatDtos.ConversationSummaryDto(
                conv.getId(),
                otherDto,
                lastMsgDto,
                unreadCount,
                active ? "ACTIVE" : "INACTIVE",
                badge,
                active
        );
    }

    private record ConnectionOrigin(String badgeLabel, String subtitleDetail) {}

    private ConnectionOrigin resolveConnectionOrigin(User userA, User userB, String storedLabel) {
        if (userA == null || userB == null) {
            return new ConnectionOrigin("DIRECTA", "Conexión directa");
        }

        try {
            // 1. Verificar si existe un match de intercambio de comisión (Match 1x1)
            String matchSql = """
                SELECT COALESCE(s.name, 'Materia')
                FROM exchange_matches em
                JOIN exchange_requests ra ON em.request_a_id = ra.id
                JOIN exchange_requests rb ON em.request_b_id = rb.id
                JOIN academic_subjects s ON ra.subject_id = s.id
                WHERE (ra.user_id = ? AND rb.user_id = ?)
                   OR (ra.user_id = ? AND rb.user_id = ?)
                LIMIT 1
                """;
            List<String> matchSubjects = jdbcTemplate.queryForList(
                    matchSql,
                    String.class,
                    userA.getId(), userB.getId(), userB.getId(), userA.getId()
            );
            if (!matchSubjects.isEmpty()) {
                String subject = matchSubjects.get(0);
                return new ConnectionOrigin("MATCH 1X1", "Match 1x1 en " + subject);
            }

            // 2. Verificar si pertenecen al mismo grupo de trabajo aceptado
            String groupSql = """
                SELECT 1
                FROM work_groups wg
                JOIN work_group_join_requests jr ON jr.group_id = wg.id
                WHERE jr.status = 'ACCEPTED'
                  AND ((wg.owner_id = ? AND jr.applicant_id = ?)
                    OR (wg.owner_id = ? AND jr.applicant_id = ?))
                LIMIT 1
                """;
            List<Integer> groups = jdbcTemplate.queryForList(
                    groupSql,
                    Integer.class,
                    userA.getId(), userB.getId(), userB.getId(), userA.getId()
            );
            if (!groups.isEmpty()) {
                return new ConnectionOrigin("GRUPO TP", "Grupo de Trabajo");
            }
        } catch (Exception ignored) {
            // Fallback si la consulta falla o en tests unitarios
        }

        // 3. Si tiene etiqueta almacenada explícita en la conversación
        if (storedLabel != null && !storedLabel.isBlank()) {
            String clean = storedLabel.trim().toUpperCase();
            if (clean.contains("MATCH")) {
                return new ConnectionOrigin("MATCH 1X1", storedLabel);
            }
            if (clean.contains("GRUPO")) {
                return new ConnectionOrigin("GRUPO TP", storedLabel);
            }
            return new ConnectionOrigin(storedLabel, storedLabel);
        }

        // 4. Default: Conexión directa
        return new ConnectionOrigin("DIRECTA", "Conexión directa");
    }

    private ChatDtos.OtherUserDto buildOtherUserDto(User user, String contextLabel) {
        Optional<PersonalData> pdOpt = personalDataRepository.findByUserId(user.getId());
        String name = "Estudiante";
        String avatar = null;
        String careerCode = null;
        String careerName = "";

        if (pdOpt.isPresent()) {
            PersonalData pd = pdOpt.get();
            String first = pd.getFirstName();
            String last = pd.getLastName();
            String full = ((first != null ? first : "") + " " + (last != null ? last : "")).trim();
            if (!full.isEmpty()) name = full;
            avatar = pd.getAvatarUrl();
            careerCode = pd.getCareerCode();

            if (careerCode != null && !careerCode.isBlank()) {
                List<String> names = jdbcTemplate.queryForList(
                        "SELECT name FROM careers WHERE code = ? LIMIT 1",
                        String.class,
                        careerCode
                );
                if (!names.isEmpty()) {
                    careerName = names.get(0);
                }
            }
        }

        String subtitle = careerName;
        if (contextLabel != null && !contextLabel.isBlank()) {
            subtitle = subtitle.isEmpty()
                    ? "Conectados por " + contextLabel
                    : subtitle + " · Conectados por " + contextLabel;
        }

        return new ChatDtos.OtherUserDto(
                user.getId(),
                name,
                avatar,
                careerCode,
                careerName,
                subtitle
        );
    }

    private ChatDtos.MessageDto toMessageDto(Message m, User currentUser) {
        boolean isMine = m.getSender().getId().equals(currentUser.getId());
        String deliveryStatus = "SENT";
        if (m.isRead()) {
            deliveryStatus = "READ";
        } else {
            deliveryStatus = "DELIVERED";
        }

        String senderName = isMine ? "Daiana A. (vos)" : getUserDisplayName(m.getSender());
        if (isMine) {
            String myName = getUserDisplayName(currentUser);
            senderName = myName + " (vos)";
        }

        return new ChatDtos.MessageDto(
                m.getId(),
                m.getConversation().getId(),
                m.getSender().getId(),
                senderName,
                m.getContent(),
                m.getCreatedAt(),
                m.getReadAt(),
                isMine,
                deliveryStatus
        );
    }

    private void ensureDemoConversations(User currentUser) {
        try {
            long nicolasId = getOrCreateDemoUser("seed-chat-nicolas", "Nicolás", "F.", "036", "Ingeniería en Informática");
            long martinaId = getOrCreateDemoUser("seed-chat-martina", "Martina", "G.", "036", "Ingeniería en Informática");
            long lautaroId = getOrCreateDemoUser("seed-chat-lautaro", "Lautaro", "R.", "035", "Ingeniería Electrónica");

            long myId = currentUser.getId();

            ensureConnection(myId, nicolasId);
            ensureConnection(myId, martinaId);
            removeConnection(myId, lautaroId);

            long convNicolas = getOrCreateConversationRow(myId, nicolasId, "MATCH 1X1", "¡Genial! Entonces presentamos el formulario de permuta hoy.");
            long convMartina = getOrCreateConversationRow(myId, martinaId, "GRUPO TP", "Subí el diagrama de clases al repo del TP Grupal.");
            long convLautaro = getOrCreateConversationRow(myId, lautaroId, "CONEXIÓN INACTIVA", "Historial conservado en modo solo lectura.");

            seedNicolasMessages(convNicolas, myId, nicolasId);
            seedSingleMessageIfEmpty(convMartina, martinaId, "Subí el diagrama de clases al repo del TP Grupal.");
            seedSingleMessageIfEmpty(convLautaro, lautaroId, "Historial conservado en modo solo lectura.");
        } catch (Exception ignored) {
            // Continuar sin interrumpir el flujo si la base es de solo lectura o en mock tests
        }
    }

    private long getOrCreateDemoUser(String googleId, String firstName, String lastName, String careerCode, String bio) {
        Long userId = jdbcTemplate.query(
                "SELECT id FROM users WHERE google_id = ?",
                (rs, rowNum) -> rs.getLong("id"),
                googleId
        ).stream().findFirst().orElse(null);

        if (userId == null) {
            userId = jdbcTemplate.queryForObject(
                    "INSERT INTO users (google_id, onboarding_completed, account_status) VALUES (?, TRUE, 'ACTIVE') RETURNING id",
                    Long.class,
                    googleId
            );
        }

        jdbcTemplate.update("""
                INSERT INTO personal_data (user_id, institutional_email, first_name, last_name, career_code, bio)
                VALUES (?, ?, ?, ?, ?, ?)
                ON CONFLICT (user_id) DO UPDATE SET
                    first_name = EXCLUDED.first_name,
                    last_name = EXCLUDED.last_name,
                    career_code = EXCLUDED.career_code
                """,
                userId,
                googleId + "@fi.uba.ar",
                firstName,
                lastName,
                careerCode,
                bio
        );

        return userId;
    }

    private void ensureConnection(long user1, long user2) {
        long a = Math.min(user1, user2);
        long b = Math.max(user1, user2);
        jdbcTemplate.update("""
                INSERT INTO user_connections (user_a_id, user_b_id)
                VALUES (?, ?)
                ON CONFLICT DO NOTHING
                """, a, b);
    }

    private void removeConnection(long user1, long user2) {
        long a = Math.min(user1, user2);
        long b = Math.max(user1, user2);
        jdbcTemplate.update("DELETE FROM user_connections WHERE user_a_id = ? AND user_b_id = ?", a, b);
    }

    private long getOrCreateConversationRow(long user1, long user2, String contextLabel, String lastMsg) {
        long a = Math.min(user1, user2);
        long b = Math.max(user1, user2);
        Long id = jdbcTemplate.query(
                "SELECT id FROM conversations WHERE user_a_id = ? AND user_b_id = ?",
                (rs, rowNum) -> rs.getLong("id"),
                a, b
        ).stream().findFirst().orElse(null);

        if (id == null) {
            id = jdbcTemplate.queryForObject("""
                    INSERT INTO conversations (user_a_id, user_b_id, context_label, last_message_text, last_message_at)
                    VALUES (?, ?, ?, ?, now())
                    RETURNING id
                    """, Long.class, a, b, contextLabel, lastMsg);
        } else {
            jdbcTemplate.update("""
                    UPDATE conversations
                    SET context_label = ?, last_message_text = ?, last_message_at = now()
                    WHERE id = ?
                    """, contextLabel, lastMsg, id);
        }
        return id;
    }

    private void seedNicolasMessages(long convId, long myUserId, long nicolasId) {
        Integer count = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM messages WHERE conversation_id = ?", Integer.class, convId);
        if (count != null && count > 0) {
            return;
        }

        OffsetDateTime t1 = OffsetDateTime.now(ZoneOffset.UTC).minusMinutes(30);
        OffsetDateTime t2 = OffsetDateTime.now(ZoneOffset.UTC).minusMinutes(25);
        OffsetDateTime t3 = OffsetDateTime.now(ZoneOffset.UTC).minusMinutes(10);

        jdbcTemplate.update("""
                INSERT INTO messages (conversation_id, sender_id, content, created_at, read_at)
                VALUES (?, ?, ?, ?, ?)
                """,
                convId,
                nicolasId,
                "¡Hola Daiana! Vi que aceptaste el match 1x1 para Algoritmos II. Yo estoy en la Comisión Méndez (C3) y necesito pasar a Buchwald (C1) por superposición laboral.",
                t1,
                t2
        );

        jdbcTemplate.update("""
                INSERT INTO messages (conversation_id, sender_id, content, created_at, read_at)
                VALUES (?, ?, ?, ?, ?)
                """,
                convId,
                myUserId,
                "¡Hola Nicolás! Sí, a mí me queda perfecto el horario de la Comisión C3 de los martes y jueves. ¿Coordinamos para cargar la confirmación antes de las 18 hs?",
                t2,
                t3
        );

        jdbcTemplate.update("""
                INSERT INTO messages (conversation_id, sender_id, content, created_at, read_at)
                VALUES (?, ?, ?, ?, ?)
                """,
                convId,
                nicolasId,
                "¡Genial! Entonces presentamos el formulario de permuta hoy. Mi padrón es 109.432 por si te lo pide el sistema al confirmar.",
                t3,
                null
        );
    }

    private void seedSingleMessageIfEmpty(long convId, long senderId, String text) {
        Integer count = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM messages WHERE conversation_id = ?", Integer.class, convId);
        if (count == null || count == 0) {
            jdbcTemplate.update("""
                    INSERT INTO messages (conversation_id, sender_id, content, created_at, read_at)
                    VALUES (?, ?, ?, now() - interval '1 day', now())
                    """,
                    convId,
                    senderId,
                    text
            );
        }
    }
}
