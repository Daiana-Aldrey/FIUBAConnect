package ar.edu.uba.fiuba.connect.chat.application;

import ar.edu.uba.fiuba.connect.chat.api.ChatDtos;
import ar.edu.uba.fiuba.connect.chat.domain.Conversation;
import ar.edu.uba.fiuba.connect.chat.domain.Message;
import ar.edu.uba.fiuba.connect.chat.infrastructure.ConversationRepository;
import ar.edu.uba.fiuba.connect.chat.infrastructure.MessageRepository;
import ar.edu.uba.fiuba.connect.connection.domain.UserBlock;
import ar.edu.uba.fiuba.connect.connection.infrastructure.UserBlockRepository;
import ar.edu.uba.fiuba.connect.connection.infrastructure.UserConnectionRepository;
import ar.edu.uba.fiuba.connect.notification.application.NotificationService;
import ar.edu.uba.fiuba.connect.notification.domain.NotificationType;
import ar.edu.uba.fiuba.connect.user.domain.PersonalData;
import ar.edu.uba.fiuba.connect.user.domain.User;
import ar.edu.uba.fiuba.connect.user.infrastructure.PersonalDataRepository;
import ar.edu.uba.fiuba.connect.user.infrastructure.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.server.ResponseStatusException;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ChatServiceTest {

    @Mock ConversationRepository conversationRepository;
    @Mock MessageRepository messageRepository;
    @Mock UserConnectionRepository connectionRepository;
    @Mock UserBlockRepository blockRepository;
    @Mock UserRepository userRepository;
    @Mock PersonalDataRepository personalDataRepository;
    @Mock NotificationService notificationService;
    @Mock JdbcTemplate jdbcTemplate;

    private ChatService chatService;

    private User currentUser;
    private User otherUser;

    @BeforeEach
    void setUp() {
        chatService = new ChatService(
                conversationRepository,
                messageRepository,
                connectionRepository,
                blockRepository,
                userRepository,
                personalDataRepository,
                notificationService,
                jdbcTemplate
        );

        currentUser = mock(User.class);
        lenient().when(currentUser.getId()).thenReturn(1L);
        lenient().when(currentUser.getAccountStatus()).thenReturn("ACTIVE");

        otherUser = mock(User.class);
        lenient().when(otherUser.getId()).thenReturn(2L);
        lenient().when(otherUser.getAccountStatus()).thenReturn("ACTIVE");

        lenient().when(userRepository.findByGoogleId("google-user-1")).thenReturn(Optional.of(currentUser));
        lenient().when(userRepository.findById(2L)).thenReturn(Optional.of(otherUser));
    }

    // =========================================================================
    // Criterio A: Control de Acceso y Estado de la Conexión
    // =========================================================================

    @Test
    @DisplayName("getOrCreateConversation: Si ya existe, retorna la conversación existente (idempotencia)")
    void getOrCreateConversation_returnsExistingConversation() {
        Conversation existing = Conversation.between(currentUser, otherUser, "MATCH 1X1");
        when(conversationRepository.findConversationBetween(currentUser, otherUser)).thenReturn(Optional.of(existing));
        when(connectionRepository.existsConnectionBetween(currentUser, otherUser)).thenReturn(true);
        when(blockRepository.findBlockBetween(currentUser, otherUser)).thenReturn(Optional.empty());

        ChatDtos.ConversationSummaryDto result = chatService.getOrCreateConversation("google-user-1", 2L);

        assertNotNull(result);
        assertEquals("ACTIVE", result.connectionStatus());
        assertTrue(result.canReply());
        verify(conversationRepository, never()).save(any(Conversation.class));
    }

    @Test
    @DisplayName("getOrCreateConversation: Si no existe pero están conectados, inserta el par ordenado y devuelve la conversación")
    void getOrCreateConversation_createsWhenConnected() {
        Conversation created = Conversation.between(currentUser, otherUser, ChatService.DIRECT_CONTEXT_LABEL);
        when(conversationRepository.findConversationBetween(currentUser, otherUser))
                .thenReturn(Optional.empty())
                .thenReturn(Optional.of(created));
        when(connectionRepository.existsConnectionBetween(currentUser, otherUser)).thenReturn(true);
        when(blockRepository.findBlockBetween(currentUser, otherUser)).thenReturn(Optional.empty());
        when(conversationRepository.insertIfAbsent(1L, 2L, "CONEXIÓN DIRECTA")).thenReturn(1);

        ChatDtos.ConversationSummaryDto result = chatService.getOrCreateConversation("google-user-1", 2L);

        assertNotNull(result);
        assertEquals("ACTIVE", result.connectionStatus());
        assertTrue(result.canReply());
        verify(conversationRepository).insertIfAbsent(1L, 2L, "CONEXIÓN DIRECTA");
        verify(conversationRepository, never()).save(any(Conversation.class));
    }

    @Test
    @DisplayName("getOrCreateConversation: Si otra request creó el par en el medio, devuelve la existente sin fallar")
    void getOrCreateConversation_handlesConcurrentRaceCondition() {
        Conversation existingFromOtherRequest = Conversation.between(currentUser, otherUser, ChatService.DIRECT_CONTEXT_LABEL);
        when(conversationRepository.findConversationBetween(currentUser, otherUser))
                .thenReturn(Optional.empty()) // primer check
                .thenReturn(Optional.of(existingFromOtherRequest)); // tras el insert idempotente
        when(connectionRepository.existsConnectionBetween(currentUser, otherUser)).thenReturn(true);
        when(blockRepository.findBlockBetween(currentUser, otherUser)).thenReturn(Optional.empty());
        when(conversationRepository.insertIfAbsent(1L, 2L, "CONEXIÓN DIRECTA")).thenReturn(0); // ya existía

        ChatDtos.ConversationSummaryDto result = chatService.getOrCreateConversation("google-user-1", 2L);

        assertNotNull(result);
        assertEquals("ACTIVE", result.connectionStatus());
        verify(conversationRepository, never()).save(any(Conversation.class));
    }

    @Test
    @DisplayName("getOrCreateConversation: Destino inexistente responde 404 y no intenta crear nada")
    void getOrCreateConversation_notFoundIfTargetMissing() {
        when(userRepository.findById(99L)).thenReturn(Optional.empty());

        ResponseStatusException ex = assertThrows(ResponseStatusException.class, () ->
                chatService.getOrCreateConversation("google-user-1", 99L)
        );

        assertEquals(HttpStatus.NOT_FOUND, ex.getStatusCode());
        verify(conversationRepository, never()).insertIfAbsent(anyLong(), anyLong(), anyString());
    }

    @Test
    @DisplayName("Resumen de conversación: sólo expone estado de conexión y carrera, sin etiquetas de origen")
    void getConversations_summaryHasNoConnectionLabels() {
        Conversation legacyRow = Conversation.between(currentUser, otherUser, "MATCH 1X1");
        when(conversationRepository.findByUser(currentUser)).thenReturn(List.of(legacyRow));
        when(connectionRepository.existsConnectionBetween(currentUser, otherUser)).thenReturn(true);
        when(blockRepository.findBlockBetween(currentUser, otherUser)).thenReturn(Optional.empty());

        List<ChatDtos.ConversationSummaryDto> result = chatService.getConversations("google-user-1");

        assertEquals(1, result.size());
        assertEquals("ACTIVE", result.get(0).connectionStatus());
        assertTrue(result.get(0).canReply());
        assertEquals("", result.get(0).otherUser().careerName());
    }

    @Test
    @DisplayName("getOrCreateConversation: Rechaza con 403 Forbidden si no tienen conexión activa")
    void getOrCreateConversation_forbiddenIfNotConnected() {
        when(conversationRepository.findConversationBetween(currentUser, otherUser)).thenReturn(Optional.empty());
        when(connectionRepository.existsConnectionBetween(currentUser, otherUser)).thenReturn(false);

        ResponseStatusException ex = assertThrows(ResponseStatusException.class, () ->
                chatService.getOrCreateConversation("google-user-1", 2L)
        );

        assertEquals(HttpStatus.FORBIDDEN, ex.getStatusCode());
        assertTrue(ex.getReason().contains("no tienen una conexión activa"));
    }

    @Test
    @DisplayName("getOrCreateConversation: Rechaza con 403 Forbidden si existe un bloqueo")
    void getOrCreateConversation_forbiddenIfBlocked() {
        when(conversationRepository.findConversationBetween(currentUser, otherUser)).thenReturn(Optional.empty());
        when(blockRepository.findBlockBetween(currentUser, otherUser)).thenReturn(Optional.of(mock(UserBlock.class)));

        ResponseStatusException ex = assertThrows(ResponseStatusException.class, () ->
                chatService.getOrCreateConversation("google-user-1", 2L)
        );

        assertEquals(HttpStatus.FORBIDDEN, ex.getStatusCode());
        assertTrue(ex.getReason().contains("bloqueo"));
    }

    @Test
    @DisplayName("getOrCreateConversation: Rechaza con 400 Bad Request si intenta chatear consigo mismo")
    void getOrCreateConversation_badRequestIfSelf() {
        ResponseStatusException ex = assertThrows(ResponseStatusException.class, () ->
                chatService.getOrCreateConversation("google-user-1", 1L)
        );

        assertEquals(HttpStatus.BAD_REQUEST, ex.getStatusCode());
    }

    @Test
    @DisplayName("sendMessage: Rechaza con 403 Forbidden si la conexión fue revocada o eliminada (Modo Solo Lectura)")
    void sendMessage_forbiddenIfConnectionRevoked() {
        Conversation conv = Conversation.between(currentUser, otherUser, "MATCH 1X1");
        when(conversationRepository.findById(10L)).thenReturn(Optional.of(conv));

        // Simular que la conexión ya NO existe en user_connections
        when(connectionRepository.existsConnectionBetween(currentUser, otherUser)).thenReturn(false);

        ResponseStatusException ex = assertThrows(ResponseStatusException.class, () ->
                chatService.sendMessage("google-user-1", 10L, "Hola!")
        );

        assertEquals(HttpStatus.FORBIDDEN, ex.getStatusCode());
        assertTrue(ex.getReason().contains("no tienen una conexión activa"));
        verify(messageRepository, never()).save(any(Message.class));
    }

    @Test
    @DisplayName("getMessages: Permite leer el historial en modo solo lectura aunque la conexión esté inactiva")
    void getMessages_allowsReadOnlyWhenDisconnected() {
        Conversation conv = Conversation.between(currentUser, otherUser, "MATCH 1X1");
        when(conversationRepository.findById(10L)).thenReturn(Optional.of(conv));

        // Conexión inactiva
        when(connectionRepository.existsConnectionBetween(currentUser, otherUser)).thenReturn(false);

        Message m1 = Message.create(conv, otherUser, "Mensaje antiguo");
        when(messageRepository.findMessagesBefore(eq(10L), isNull(), any(Pageable.class)))
                .thenReturn(List.of(m1));

        ChatDtos.MessagesPageDto page = chatService.getMessages("google-user-1", 10L, null, 30);

        assertNotNull(page);
        assertEquals("INACTIVE", page.connectionStatus());
        assertFalse(page.canReply()); // Solo lectura habilitada en frontend
        assertEquals(1, page.messages().size());
        assertEquals("Mensaje antiguo", page.messages().get(0).content());
    }

    // =========================================================================
    // Criterio B: Validación de Payload, Envío y Sanitización
    // =========================================================================

    @Test
    @DisplayName("sendMessage: Envía mensaje con éxito, sanitiza XSS, actualiza conversación y notifica")
    void sendMessage_successWithSanitizationAndNotification() {
        Conversation conv = spy(Conversation.between(currentUser, otherUser, "MATCH 1X1"));
        when(conversationRepository.findById(10L)).thenReturn(Optional.of(conv));
        when(connectionRepository.existsConnectionBetween(currentUser, otherUser)).thenReturn(true);
        when(blockRepository.findBlockBetween(currentUser, otherUser)).thenReturn(Optional.empty());

        Message savedMsg = Message.create(conv, currentUser, "¡Hola Nicolás! Probando sanitización.");
        when(messageRepository.save(any(Message.class))).thenReturn(savedMsg);

        PersonalData myPd = mock(PersonalData.class);
        when(myPd.getFirstName()).thenReturn("Daiana");
        when(myPd.getLastName()).thenReturn("A.");
        when(personalDataRepository.findByUserId(1L)).thenReturn(Optional.of(myPd));

        // Input con tags HTML peligrosos
        String maliciousInput = "<script>alert('xss')</script>¡Hola Nicolás! Probando sanitización.";
        ChatDtos.MessageDto result = chatService.sendMessage("google-user-1", 10L, maliciousInput);

        assertNotNull(result);
        assertEquals("¡Hola Nicolás! Probando sanitización.", result.content());
        assertTrue(result.isMine());

        // Verificar que se guardó el mensaje sanitizado
        ArgumentCaptor<Message> msgCaptor = ArgumentCaptor.forClass(Message.class);
        verify(messageRepository).save(msgCaptor.capture());
        assertEquals("¡Hola Nicolás! Probando sanitización.", msgCaptor.getValue().getContent());

        // Verificar actualización de última actividad en la conversación
        verify(conv).updateLastMessage(eq("¡Hola Nicolás! Probando sanitización."), any(OffsetDateTime.class));

        // Verificar disparo de notificación al destinatario
        verify(notificationService).notifyUser(
                eq(otherUser),
                eq(NotificationType.NEW_MESSAGE),
                contains("Daiana A."),
                contains("¡Hola Nicolás!"),
                contains("/conexiones/chat/"),
                eq(currentUser),
                startsWith("chat_msg_"),
                isNull(),
                isNull()
        );
    }

    @Test
    @DisplayName("sendMessage: Falla con 400 Bad Request si el contenido es vacío o solo espacios")
    void sendMessage_badRequestIfEmpty() {
        Conversation conv = Conversation.between(currentUser, otherUser, "MATCH 1X1");
        when(conversationRepository.findById(10L)).thenReturn(Optional.of(conv));
        when(connectionRepository.existsConnectionBetween(currentUser, otherUser)).thenReturn(true);
        when(blockRepository.findBlockBetween(currentUser, otherUser)).thenReturn(Optional.empty());

        ResponseStatusException ex = assertThrows(ResponseStatusException.class, () ->
                chatService.sendMessage("google-user-1", 10L, "     ")
        );

        assertEquals(HttpStatus.BAD_REQUEST, ex.getStatusCode());
        verify(messageRepository, never()).save(any(Message.class));
    }

    @Test
    @DisplayName("sendMessage: Falla con 400 Bad Request si excede los 2000 caracteres")
    void sendMessage_badRequestIfTooLong() {
        Conversation conv = Conversation.between(currentUser, otherUser, "MATCH 1X1");
        when(conversationRepository.findById(10L)).thenReturn(Optional.of(conv));
        when(connectionRepository.existsConnectionBetween(currentUser, otherUser)).thenReturn(true);
        when(blockRepository.findBlockBetween(currentUser, otherUser)).thenReturn(Optional.empty());

        String longText = "a".repeat(2001);

        ResponseStatusException ex = assertThrows(ResponseStatusException.class, () ->
                chatService.sendMessage("google-user-1", 10L, longText)
        );

        assertEquals(HttpStatus.BAD_REQUEST, ex.getStatusCode());
        assertTrue(ex.getReason().contains("excede el límite máximo"));
        verify(messageRepository, never()).save(any(Message.class));
    }

    // =========================================================================
    // Criterio C: Estado de Lectura
    // =========================================================================

    @Test
    @DisplayName("markAsRead: Marca los mensajes no leídos del otro participante como leídos")
    void markAsRead_success() {
        Conversation conv = Conversation.between(currentUser, otherUser, "MATCH 1X1");
        when(conversationRepository.findById(10L)).thenReturn(Optional.of(conv));
        when(messageRepository.markConversationMessagesAsRead(eq(conv.getId()), eq(1L), any(OffsetDateTime.class)))
                .thenReturn(3);

        ChatDtos.MarkAsReadResponse res = chatService.markAsRead("google-user-1", 10L);

        assertEquals(3, res.updatedCount());
        verify(messageRepository).markConversationMessagesAsRead(eq(conv.getId()), eq(1L), any(OffsetDateTime.class));
    }
}
