package ar.edu.uba.fiuba.connect.assistant.api;

import ar.edu.uba.fiuba.connect.assistant.api.AssistantDtos.AssistantQueryRequest;
import ar.edu.uba.fiuba.connect.assistant.api.AssistantDtos.AssistantQueryResponse;
import ar.edu.uba.fiuba.connect.assistant.application.AssistantService;
import ar.edu.uba.fiuba.connect.forum.application.ForumAccessService;
import ar.edu.uba.fiuba.connect.user.domain.User;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/assistant")
@Tag(name = "Asistente académico", description = "Consultas en lenguaje natural sobre contenido real de FIUBA Connect (HU 28)")
public class AssistantController {

    private final ForumAccessService access;
    private final AssistantService assistantService;

    public AssistantController(ForumAccessService access, AssistantService assistantService) {
        this.access = access;
        this.assistantService = assistantService;
    }

    @PostMapping("/query")
    @Operation(summary = "Consultar al asistente académico")
    @ApiResponse(responseCode = "200", description = "Respuesta fundamentada en fuentes reales de la plataforma")
    @ApiResponse(responseCode = "400", description = "Consulta vacía o fuera de los límites permitidos")
    @ApiResponse(responseCode = "401", description = "Sesión no autenticada")
    @ApiResponse(responseCode = "403", description = "Onboarding incompleto")
    public AssistantQueryResponse query(
            @Valid @RequestBody AssistantQueryRequest request,
            @AuthenticationPrincipal OidcUser user) {
        Long userId = null;
        if (user != null) {
            User appUser = access.requireCompleted(user.getSubject());
            userId = appUser.getId();
        }
        return assistantService.query(userId, request);
    }
}
