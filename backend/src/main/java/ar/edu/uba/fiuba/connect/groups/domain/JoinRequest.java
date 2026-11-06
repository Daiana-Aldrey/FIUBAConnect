package ar.edu.uba.fiuba.connect.groups.domain;

public record JoinRequest(long id, long groupId, String proposal, boolean full, String applicantName, JoinRequestStatus status) {}
