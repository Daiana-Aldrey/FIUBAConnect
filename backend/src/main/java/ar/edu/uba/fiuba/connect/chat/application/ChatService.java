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
    public static final String DIRECT_CONTEXT_LABEL = "CONEXIÓN DIRECTA";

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
        return conversationRepository.findByUser(currentUser).stream()
                .map(conv -> toSummaryDto(conv, currentUser))
                .toList();
    }

    /**
     * Devuelve la conversación 1 a 1 entre el usuario actual y el destino.
     * Si no existe, la crea, pero sólo si ambos están conectados y no hay bloqueos.
     * El origen del chat se deriva de los datos (intercambio 1x1, grupo de trabajo) y no de un label enviado por el cliente.
     */
    public ChatDtos.ConversationSummaryDto getOrCreateConversation(String userGoogleId, Long targetUserId) {
        User currentUser = requireActiveUser(userGoogleId);
        if (targetUserId == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Falta el usuario destino");
        }
        if (currentUser.getId().equals(targetUserId)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "No puedes iniciar una conversación contigo mismo");
        }

        User targetUser = userRepository.findById(targetUserId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Usuario destino no encontrado"));

        Optional<Conversation> existing = conversationRepository.findConversationBetween(currentUser, targetUser);
        if (existing.isPresent()) {
            return toSummaryDto(existing.get(), currentUser);
        }

        // Crear sólo si hay conexión activa entre ambos
        validateActiveConnection(currentUser, targetUser);

        // Insert idempotente: si otra request creó la conversación en el medio, no falla la transacción.
        long userAId = Math.min(currentUser.getId(), targetUser.getId());
        long userBId = Math.max(currentUser.getId(), targetUser.getId());
        conversationRepository.insertIfAbsent(userAId, userBId, DIRECT_CONTEXT_LABEL);

        Conversation conv = conversationRepository.findConversationBetween(currentUser, targetUser)
                .orElseThrow(() -> new IllegalStateException("La conversación no quedó persistida entre los usuarios " + userAId + " y " + userBId));
        return toSummaryDto(conv, currentUser);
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

        ChatDtos.OtherUserDto otherDto = buildOtherUserDto(other);

        ChatDtos.LastMessageDto lastMsgDto = null;
        if (conv.getLastMessageText() != null) {
            lastMsgDto = new ChatDtos.LastMessageDto(
                    conv.getLastMessageText(),
                    conv.getLastMessageAt(),
                    false // isMine se calcula en detalle de mensajes
            );
        }

        int unreadCount = messageRepository.countUnreadInConversation(conv.getId(), currentUser.getId());

        return new ChatDtos.ConversationSummaryDto(
                conv.getId(),
                otherDto,
                lastMsgDto,
                unreadCount,
                active ? "ACTIVE" : "INACTIVE",
                active
        );
    }

    private ChatDtos.OtherUserDto buildOtherUserDto(User user) {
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

        return new ChatDtos.OtherUserDto(
                user.getId(),
                name,
                avatar,
                careerCode,
                careerName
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
}
