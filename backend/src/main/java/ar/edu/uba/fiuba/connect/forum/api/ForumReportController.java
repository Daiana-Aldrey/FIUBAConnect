package ar.edu.uba.fiuba.connect.forum.api;

import ar.edu.uba.fiuba.connect.forum.application.ForumReportService;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/forums")
public class ForumReportController {

    private final ForumReportService reports;

    public ForumReportController(ForumReportService reports) {
        this.reports = reports;
    }

    @PostMapping("/posts/{postId}/reports")
    @ResponseStatus(HttpStatus.CREATED)
    public ReportResponse reportPost(
            @PathVariable long postId,
            @AuthenticationPrincipal OidcUser user,
            @RequestBody ReportRequest request) {
        long id = reports.reportPost(
                user.getSubject(), postId, request.reason(), request.description());
        return new ReportResponse(id);
    }

    @PostMapping("/comments/{commentId}/reports")
    @ResponseStatus(HttpStatus.CREATED)
    public ReportResponse reportComment(
            @PathVariable long commentId,
            @AuthenticationPrincipal OidcUser user,
            @RequestBody ReportRequest request) {
        long id = reports.reportComment(
                user.getSubject(), commentId, request.reason(), request.description());
        return new ReportResponse(id);
    }

    public record ReportRequest(String reason, String description) {}

    public record ReportResponse(long id) {}
}
