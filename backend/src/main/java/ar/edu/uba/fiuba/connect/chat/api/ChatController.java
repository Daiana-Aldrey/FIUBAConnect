package ar.edu.uba.fiuba.connect.chat.api;

import ar.edu.uba.fiuba.connect.chat.application.ChatService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/conversations")
@Tag(name = "Chat", description = "Mensajería privada entre conexiones académicas")
public class ChatController {

    private final ChatService chatService;

    public ChatController(ChatService chatService) {
        this.chatService = chatService;
    }

    @GetMapping
    @Operation(summary = "Listar conversaciones activas del usuario")
    public List<ChatDtos.ConversationSummaryDto> getConversations(
            @AuthenticationPrincipal OidcUser user
    ) {
        return chatService.getConversations(user.getSubject());
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Crear o recuperar conversación 1 a 1 con un usuario conectado")
    public ChatDtos.ConversationSummaryDto getOrCreateConversation(
            @AuthenticationPrincipal OidcUser user,
            @RequestBody ChatDtos.CreateConversationRequest request
    ) {
        return chatService.getOrCreateConversation(
                user.getSubject(),
                request.targetUserId(),
                request.contextLabel()
        );
    }

    @GetMapping("/{id}")
    @Operation(summary = "Obtener el detalle y estado de una conversación")
    public ChatDtos.ConversationSummaryDto getConversation(
            @AuthenticationPrincipal OidcUser user,
            @PathVariable Long id
    ) {
        return chatService.getConversation(user.getSubject(), id);
    }

    @GetMapping("/{id}/messages")
    @Operation(summary = "Obtener historial de mensajes de la conversación ordenados cronológicamente")
    public ChatDtos.MessagesPageDto getMessages(
            @AuthenticationPrincipal OidcUser user,
            @PathVariable Long id,
            @RequestParam(required = false) Long beforeId,
            @RequestParam(defaultValue = "30") int limit
    ) {
        return chatService.getMessages(user.getSubject(), id, beforeId, limit);
    }

    @PostMapping("/{id}/messages")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Enviar un mensaje dentro de una conversación activa")
    public ChatDtos.MessageDto sendMessage(
            @AuthenticationPrincipal OidcUser user,
            @PathVariable Long id,
            @RequestBody ChatDtos.SendMessageRequest request
    ) {
        return chatService.sendMessage(user.getSubject(), id, request.content());
    }

    @PutMapping("/{id}/read")
    @Operation(summary = "Marcar los mensajes no leídos de una conversación como leídos")
    public ChatDtos.MarkAsReadResponse markAsRead(
            @AuthenticationPrincipal OidcUser user,
            @PathVariable Long id
    ) {
        return chatService.markAsRead(user.getSubject(), id);
    }
}
