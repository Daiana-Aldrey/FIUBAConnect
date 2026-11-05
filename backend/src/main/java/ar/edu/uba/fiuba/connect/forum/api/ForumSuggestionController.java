package ar.edu.uba.fiuba.connect.forum.api;

import ar.edu.uba.fiuba.connect.forum.application.ForumAccessService;
import ar.edu.uba.fiuba.connect.forum.application.ForumSuggestionService;
import ar.edu.uba.fiuba.connect.user.domain.User;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/forums")
@Tag(name = "Foros", description = "Catálogos de foros académicos")
public class ForumSuggestionController {

    private final ForumAccessService access;
    private final ForumSuggestionService suggestions;

    public ForumSuggestionController(ForumAccessService access, ForumSuggestionService suggestions) {
        this.access = access;
        this.suggestions = suggestions;
    }

    @GetMapping("/posts/{id}/suggestions")
    @Operation(summary = "Contenido relacionado con una consulta")
    @ApiResponse(responseCode = "200", description = "Consultas similares, respuestas destacadas y materiales; vacío si la publicación no es una consulta")
    @ApiResponse(responseCode = "404", description = "Publicación inexistente")
    public ForumSuggestionService.Suggestions getSuggestions(@PathVariable Long id, @AuthenticationPrincipal OidcUser user) {
        User appUser = access.requireCompleted(user.getSubject());
        return suggestions.forPost(id, appUser.getId());
    }
}
