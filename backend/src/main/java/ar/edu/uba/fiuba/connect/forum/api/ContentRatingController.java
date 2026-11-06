package ar.edu.uba.fiuba.connect.forum.api;

import ar.edu.uba.fiuba.connect.forum.application.ContentRatingService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/forums/ratings")
@Tag(name = "Valoraciones", description = "Sistema de valoraciones LIKE/DISLIKE para contenido académico")
public class ContentRatingController {

    private final ContentRatingService ratingService;

    public ContentRatingController(ContentRatingService ratingService) {
        this.ratingService = ratingService;
    }

    @PostMapping
    @Operation(summary = "Valorar contenido (LIKE/DISLIKE) o cambiar voto existente")
    public ContentRatingService.RatingResult rateContent(
            @AuthenticationPrincipal OidcUser user,
            @RequestBody ContentRatingService.RateContentRequest request) {
        return ratingService.rateContent(user.getSubject(), request);
    }

    @DeleteMapping("/{contentType}/{contentId}")
    @Operation(summary = "Retirar propia valoración")
    public ContentRatingService.RatingResult removeRating(
            @AuthenticationPrincipal OidcUser user,
            @PathVariable String contentType,
            @PathVariable Long contentId) {
        return ratingService.removeRating(user.getSubject(), contentType, contentId);
    }

    @GetMapping("/{contentType}/{contentId}/summary")
    @Operation(summary = "Obtener resumen de valoraciones de un contenido")
    public ContentRatingService.RatingSummary getRatingSummary(
            @PathVariable String contentType,
            @PathVariable Long contentId) {
        return ratingService.getRatingSummary(contentType, contentId);
    }

    @GetMapping("/{contentType}/{contentId}/my-vote")
    @Operation(summary = "Obtener voto del usuario actual en un contenido")
    public ContentRatingService.UserVoteDTO getMyVote(
            @AuthenticationPrincipal OidcUser user,
            @PathVariable String contentType,
            @PathVariable Long contentId) {
        return ratingService.getUserVote(user.getSubject(), contentType, contentId);
    }
}