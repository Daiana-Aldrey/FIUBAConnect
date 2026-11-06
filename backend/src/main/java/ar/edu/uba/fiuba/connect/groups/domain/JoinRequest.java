package ar.edu.uba.fiuba.connect.groups.domain;

public record JoinRequest(long id, long groupId, String groupName, String applicantName, JoinRequestStatus status) {}
