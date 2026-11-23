package ar.edu.uba.fiuba.connect.groups.domain;

import java.util.List;

public record JoinRequest(long id, long groupId, String proposal, boolean full, long applicantId, String applicantName,
                          long ownerId, String ownerName, JoinRequestStatus status, Course course) {
    public record Course(String subject, String commission, List<String> professors, int year, int semester) {}
}
