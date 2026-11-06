package ar.edu.uba.fiuba.connect.groups.domain;

public record WorkGroup(long id, long subjectId, long sectionId, long ownerId,
                        String name, String proposal, String availability) {
    public boolean isOwnedBy(long studentId) {
        return ownerId == studentId;
    }
}
