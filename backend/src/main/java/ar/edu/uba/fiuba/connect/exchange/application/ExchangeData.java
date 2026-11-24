package ar.edu.uba.fiuba.connect.exchange.application;

import java.util.List;

public record ExchangeData(
        List<SubjectView> subjects,
        List<RequestView> requests
) {

    public record SubjectView(String id, String name, List<CommissionView> commissions) {
    }

    public record CommissionView(String id, String schedule) {
    }

    public record RequestView(
            String id,
            String subjectId,
            String subjectName,
            String currentId,
            String desiredId,
            String status,
            boolean myAcceptance,
            boolean peerAcceptance,
            ContactView contact
    ) {
    }

    public record ContactView(Long userId, String name, String email) {
    }
}
