package ar.edu.uba.fiuba.connect.forum.api;

import ar.edu.uba.fiuba.connect.forum.api.ForumController.PageResponse;
import ar.edu.uba.fiuba.connect.forum.application.ForumAccessService;
import ar.edu.uba.fiuba.connect.forum.application.ForumSearchService;
import ar.edu.uba.fiuba.connect.forum.application.ForumSearchService.Criteria;
import ar.edu.uba.fiuba.connect.forum.application.ForumSearchService.Kind;
import ar.edu.uba.fiuba.connect.forum.application.ForumSearchService.Sort;
import ar.edu.uba.fiuba.connect.forum.application.ForumSearchService.SearchResultDto;
import ar.edu.uba.fiuba.connect.user.domain.User;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.util.Locale;

@RestController
@RequestMapping("/forums")
@Tag(name = "Foros", description = "Catálogos de foros académicos")
public class ForumSearchController {

    private final ForumAccessService access;
    private final ForumSearchService search;

    public ForumSearchController(ForumAccessService access, ForumSearchService search) {
        this.access = access;
        this.search = search;
    }

    @GetMapping("/search")
    @Operation(summary = "Buscar consultas, respuestas y materiales")
    @ApiResponse(responseCode = "200", description = "Resultados paginados por relevancia; se priorizan las materias en curso")
    @ApiResponse(responseCode = "400", description = "type inválido (QUESTION, ANSWER o MATERIAL)")
    @ApiResponse(responseCode = "404", description = "Materia, cátedra o tema inexistente")
    public PageResponse<SearchResultDto> search(
            @RequestParam(required = false) String q,
            @RequestParam(required = false) String subject_code,
            @RequestParam(required = false) Long professorship_id,
            @RequestParam(required = false) Long topic_id,
            @RequestParam(required = false) String type,
            @RequestParam(defaultValue = "RELEVANCE") Sort sort,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @AuthenticationPrincipal OidcUser user) {
        User appUser = access.requireCompleted(user.getSubject());
        Criteria criteria = new Criteria(q, blankToNull(subject_code), professorship_id, topic_id, kind(type), page, size, sort);
        return search.search(criteria, appUser.getId());
    }

    private static Kind kind(String value) {
        if (value == null || value.isBlank()) return null;
        try {
            return Kind.valueOf(value.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "type inválido");
        }
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value;
    }
}
