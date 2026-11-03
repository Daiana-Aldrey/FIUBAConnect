package ar.edu.uba.fiuba.connect.forum.api;

import ar.edu.uba.fiuba.connect.forum.application.ForumAccessService;
import ar.edu.uba.fiuba.connect.forum.application.ForumSubjectCatalogService;
import ar.edu.uba.fiuba.connect.forum.application.ForumSubjectCatalogService.SubjectForumDto;
import ar.edu.uba.fiuba.connect.forum.application.ForumSubjectCatalogService.SubjectForumsResponse;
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
public class ForumSubjectCatalogController {

    private final ForumAccessService access;
    private final ForumSubjectCatalogService catalog;

    public ForumSubjectCatalogController(ForumAccessService access, ForumSubjectCatalogService catalog) {
        this.access = access;
        this.catalog = catalog;
    }

    @GetMapping("/subject-forums")
    @Operation(summary = "Foros generales por materia, separando las materias en curso")
    @ApiResponse(responseCode = "200", description = "Foros de materia con cantidad de cátedras y publicaciones")
    public SubjectForumsResponse list(@AuthenticationPrincipal OidcUser user) {
        User appUser = access.requireCompleted(user.getSubject());
        return catalog.forUser(appUser.getId());
    }

    @GetMapping("/subject-forums/{code}")
    @Operation(summary = "Foro general de una materia")
    @ApiResponse(responseCode = "200", description = "Datos del foro de la materia")
    @ApiResponse(responseCode = "404", description = "Materia inexistente")
    public SubjectForumDto get(@PathVariable String code, @AuthenticationPrincipal OidcUser user) {
        access.requireCompleted(user.getSubject());
        return catalog.get(code);
    }
}
