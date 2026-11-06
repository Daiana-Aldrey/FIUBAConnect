package ar.edu.uba.fiuba.connect.groups.application;

import ar.edu.uba.fiuba.connect.groups.domain.WorkGroup;
import ar.edu.uba.fiuba.connect.groups.infrastructure.WorkGroupRepository;
import ar.edu.uba.fiuba.connect.user.domain.User;
import ar.edu.uba.fiuba.connect.user.infrastructure.UserRepository;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class WorkGroupService {
    private final WorkGroupRepository groups;
    private final UserRepository users;

    public WorkGroupService(WorkGroupRepository groups, UserRepository users) {
        this.groups = groups;
        this.users = users;
    }

    public record Group(long id, long subjectId, long sectionId, String name, String proposal,
                        String availability, boolean mine) {
        static Group forStudent(WorkGroup group, long studentId) {
            return new Group(group.id(), group.subjectId(), group.sectionId(), group.name(), group.proposal(),
                group.availability(), group.isOwnedBy(studentId));
        }
    }

    private long student(String googleId) {
        return users.findByGoogleId(googleId).filter(User::isOnboardingCompleted).map(User::getId)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.FORBIDDEN, "Completá tu perfil para acceder a los grupos"));
    }

    private void requireSection(long subjectId, long sectionId) {
        if (!groups.sectionExists(subjectId, sectionId)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "La comisión no corresponde a la materia");
        }
    }

    @Transactional
    public Group publish(String googleId, long subjectId, long sectionId, String name, String proposal, String availability) {
        long owner = student(googleId);
        requireSection(subjectId, sectionId);
        String schedule = availability == null || availability.isBlank() ? null : availability.strip();
        WorkGroup group = groups.create(subjectId, sectionId, owner, name.strip(), proposal.strip(), schedule);
        return Group.forStudent(group, owner);
    }

    @Transactional(readOnly = true)
    public List<Group> list(String googleId, long subjectId, long sectionId) {
        long viewer = student(googleId);
        requireSection(subjectId, sectionId);
        return groups.findOpen(subjectId, sectionId).stream().map(group -> Group.forStudent(group, viewer)).toList();
    }
}
