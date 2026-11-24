package ar.edu.uba.fiuba.connect.groups.application;

import ar.edu.uba.fiuba.connect.groups.domain.GroupMember;
import ar.edu.uba.fiuba.connect.groups.domain.OwnedPublication;
import ar.edu.uba.fiuba.connect.groups.domain.WorkGroup;
import ar.edu.uba.fiuba.connect.groups.infrastructure.WorkGroupRepository;
import ar.edu.uba.fiuba.connect.reviews.ReviewsData.SubjectOption;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class WorkGroupService {
    private final WorkGroupRepository groups;
    private final GroupStudentAccess access;

    public WorkGroupService(WorkGroupRepository groups, GroupStudentAccess access) {
        this.groups = groups;
        this.access = access;
    }

    public record Group(long id, long subjectId, long sectionId, int memberCount, int capacity, String proposal,
                        String availability, boolean mine, List<GroupMember> members) {
        static Group forStudent(WorkGroup group, long studentId, List<GroupMember> members) {
            return new Group(group.id(), group.subjectId(), group.sectionId(), group.memberCount(), group.capacity(), group.proposal(),
                group.availability(), group.isOwnedBy(studentId), members);
        }
    }

    @Transactional(readOnly = true)
    public List<SubjectOption> subjects(String googleId) {
        return groups.findInProgressSubjects(access.student(googleId));
    }

    public List<OwnedPublication> mine(String googleId) {
        return groups.findOwned(access.student(googleId));
    }

    @Transactional
    public void complete(String googleId, long groupId) {
        if (!groups.markComplete(groupId, access.student(googleId))) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Publicación no disponible para tu usuario");
        }
    }

    private void requireSectionAndInProgress(long studentId, long subjectId, long sectionId) {
        if (!groups.sectionExists(subjectId, sectionId)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "La comisión no corresponde a la materia");
        }
        if (!groups.isSubjectInProgress(studentId, subjectId)) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "Solo podés buscar o publicar grupos para materias que estés cursando");
        }
    }

    @Transactional
    public Group publish(String googleId, long subjectId, long sectionId, int memberCount, int capacity, String proposal, String availability) {
        long owner = access.student(googleId);
        requireSectionAndInProgress(owner, subjectId, sectionId);
        String schedule = availability == null || availability.isBlank() ? null : availability.strip();
        if (memberCount >= capacity) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Indicá al menos una vacante para publicar");
        }
        WorkGroup group = groups.create(subjectId, sectionId, owner, memberCount, capacity, proposal.strip(), schedule);
        return Group.forStudent(group, owner, groups.findMembers(List.of(group.id())).getOrDefault(group.id(), List.of()));
    }

    @Transactional(readOnly = true)
    public List<Group> list(String googleId, long subjectId, long sectionId) {
        long viewer = access.student(googleId);
        requireSectionAndInProgress(viewer, subjectId, sectionId);
        List<WorkGroup> visible = groups.findVisible(subjectId, sectionId, viewer);
        Map<Long, List<GroupMember>> members = groups.findMembers(visible.stream().map(WorkGroup::id).toList());
        return visible.stream()
            .map(group -> Group.forStudent(group, viewer, members.getOrDefault(group.id(), List.of())))
            .toList();
    }
}
