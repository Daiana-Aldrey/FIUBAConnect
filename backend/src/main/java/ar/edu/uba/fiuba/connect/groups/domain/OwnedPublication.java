package ar.edu.uba.fiuba.connect.groups.domain;

import java.util.List;

public record OwnedPublication(long id, String subject, String commission, int year, int semester,
                               int memberCount, int capacity, String proposal, String availability, boolean mine,
                               List<GroupMember> members) {
    public OwnedPublication withMembers(List<GroupMember> groupMembers) {
        return new OwnedPublication(id, subject, commission, year, semester, memberCount, capacity, proposal,
                availability, mine, groupMembers);
    }
}
