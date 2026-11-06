package ar.edu.uba.fiuba.connect.notification.application;

import ar.edu.uba.fiuba.connect.calendar.domain.UserEvent;
import ar.edu.uba.fiuba.connect.calendar.infrastructure.UserEventRepository;
import ar.edu.uba.fiuba.connect.forum.domain.Comment;
import ar.edu.uba.fiuba.connect.forum.domain.Post;
import ar.edu.uba.fiuba.connect.notification.api.NotificationDtos;
import ar.edu.uba.fiuba.connect.notification.domain.*;
import ar.edu.uba.fiuba.connect.notification.infrastructure.*;
import ar.edu.uba.fiuba.connect.user.domain.PersonalData;
import ar.edu.uba.fiuba.connect.user.domain.User;
import ar.edu.uba.fiuba.connect.user.infrastructure.PersonalDataRepository;
import ar.edu.uba.fiuba.connect.user.infrastructure.UserRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.*;

@Service
public class NotificationService {

    private final NotificationRepository notificationRepository;
    private final NotificationPreferencesRepository preferencesRepository;
    private final FollowedSubjectRepository followedSubjectRepository;
    private final FollowedProfessorshipRepository followedProfessorshipRepository;
    private final UserEventRepository userEventRepository;
    private final UserRepository userRepository;
    private final PersonalDataRepository personalDataRepository;
    private final JdbcTemplate jdbcTemplate;

    public NotificationService(
            NotificationRepository notificationRepository,
            NotificationPreferencesRepository preferencesRepository,
            FollowedSubjectRepository followedSubjectRepository,
            FollowedProfessorshipRepository followedProfessorshipRepository,
            UserEventRepository userEventRepository,
            UserRepository userRepository,
            PersonalDataRepository personalDataRepository,
            JdbcTemplate jdbcTemplate
    ) {
        this.notificationRepository = notificationRepository;
        this.preferencesRepository = preferencesRepository;
        this.followedSubjectRepository = followedSubjectRepository;
        this.followedProfessorshipRepository = followedProfessorshipRepository;
        this.userEventRepository = userEventRepository;
        this.userRepository = userRepository;
        this.personalDataRepository = personalDataRepository;
        this.jdbcTemplate = jdbcTemplate;
    }

    @Transactional
    public Notification notifyUser(
            User recipient,
            NotificationType type,
            String title,
            String message,
            String linkUrl,
            User actor,
            String referenceId,
            Post post,
            Comment comment
    ) {
        if (recipient == null) {
            return null;
        }

        // Si el actor es el mismo destinatario, no se auto-notifica
        if (actor != null && actor.getId().equals(recipient.getId())) {
            return null;
        }

        NotificationPreferences preferences = getOrCreatePreferences(recipient);
        if (!preferences.isEnabledFor(type)) {
            return null;
        }

        String effectiveTitle = (title != null && !title.isBlank()) ? title : type.getDefaultTitle();
        String effectiveLink = (linkUrl != null && !linkUrl.isBlank()) ? linkUrl : "";
        if (effectiveLink.isBlank() && post != null) {
            effectiveLink = "/foros/p/" + post.getId();
        }

        Notification notification = Notification.create(
                recipient,
                type.name(),
                effectiveTitle,
                message,
                effectiveLink,
                actor,
                referenceId,
                post,
                comment
        );

        return notificationRepository.save(notification);
    }

    @Transactional(readOnly = true)
    public NotificationDtos.PageResponse<NotificationDtos.NotificationDto> getNotifications(
            User user,
            boolean unreadOnly,
            int page,
            int size
    ) {
        Pageable pageable = PageRequest.of(Math.max(0, page), Math.max(1, size));
        Page<Notification> notificationPage = unreadOnly
                ? notificationRepository.findByUser_IdAndReadAtIsNullOrderByCreatedAtDesc(user.getId(), pageable)
                : notificationRepository.findByUser_IdOrderByCreatedAtDesc(user.getId(), pageable);

        List<NotificationDtos.NotificationDto> dtos = notificationPage.getContent().stream()
                .map(this::toDto)
                .toList();

        return new NotificationDtos.PageResponse<>(
                dtos,
                notificationPage.getNumber(),
                notificationPage.getSize(),
                notificationPage.getTotalElements(),
                notificationPage.getTotalPages()
        );
    }

    @Transactional(readOnly = true)
    public int getUnreadCount(User user) {
        return notificationRepository.countByUser_IdAndReadAtIsNull(user.getId());
    }

    @Transactional
    public void markAsRead(User user, Long notificationId) {
        Notification notification = notificationRepository.findByIdAndUser_Id(notificationId, user.getId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Notificación no encontrada"));
        notification.markAsRead();
    }

    @Transactional
    public int markAllAsRead(User user) {
        return notificationRepository.markAllAsRead(user.getId(), OffsetDateTime.now(ZoneOffset.UTC));
    }

    @Transactional
    public void deleteNotification(User user, Long notificationId) {
        Notification notification = notificationRepository.findByIdAndUser_Id(notificationId, user.getId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Notificación no encontrada"));
        notificationRepository.delete(notification);
    }

    @Transactional
    public int deleteAllNotifications(User user) {
        return notificationRepository.deleteAllByUser_Id(user.getId());
    }

    @Transactional
    public NotificationPreferences getOrCreatePreferences(User user) {
        return preferencesRepository.findById(user.getId())
                .orElseGet(() -> preferencesRepository.save(NotificationPreferences.defaultPreferences(user)));
    }

    @Transactional(readOnly = true)
    public NotificationDtos.NotificationPreferencesDto getPreferencesDto(User user) {
        NotificationPreferences p = getOrCreatePreferences(user);
        return new NotificationDtos.NotificationPreferencesDto(
                p.isConnectionRequestsEnabled(),
                p.isConnectionAcceptedEnabled(),
                p.isMessagesEnabled(),
                p.isMatchesEnabled(),
                p.isMatchUpdatesEnabled(),
                p.isContentCommentsEnabled(),
                p.isFollowedContentEnabled(),
                p.isAcademicRemindersEnabled()
        );
    }

    @Transactional
    public NotificationDtos.NotificationPreferencesDto updatePreferences(User user, NotificationDtos.NotificationPreferencesDto dto) {
        NotificationPreferences p = getOrCreatePreferences(user);
        p.update(
                dto.connectionRequestsEnabled(),
                dto.connectionAcceptedEnabled(),
                dto.messagesEnabled(),
                dto.matchesEnabled(),
                dto.matchUpdatesEnabled(),
                dto.contentCommentsEnabled(),
                dto.followedContentEnabled(),
                dto.academicRemindersEnabled()
        );
        preferencesRepository.save(p);
        return dto;
    }

    @Transactional
    public void followSubject(User user, String subjectCode) {
        if (!followedSubjectRepository.existsByUserIdAndSubjectCode(user.getId(), subjectCode)) {
            followedSubjectRepository.save(new FollowedSubject(user.getId(), subjectCode));
        }
    }

    @Transactional
    public void unfollowSubject(User user, String subjectCode) {
        followedSubjectRepository.deleteByUserIdAndSubjectCode(user.getId(), subjectCode);
    }

    @Transactional(readOnly = true)
    public boolean isFollowingSubject(User user, String subjectCode) {
        return followedSubjectRepository.existsByUserIdAndSubjectCode(user.getId(), subjectCode);
    }

    @Transactional
    public void followProfessorship(User user, Long professorshipId) {
        if (!followedProfessorshipRepository.existsByUserIdAndProfessorshipId(user.getId(), professorshipId)) {
            followedProfessorshipRepository.save(new FollowedProfessorship(user.getId(), professorshipId));
        }
    }

    @Transactional
    public void unfollowProfessorship(User user, Long professorshipId) {
        followedProfessorshipRepository.deleteByUserIdAndProfessorshipId(user.getId(), professorshipId);
    }

    @Transactional(readOnly = true)
    public boolean isFollowingProfessorship(User user, Long professorshipId) {
        return followedProfessorshipRepository.existsByUserIdAndProfessorshipId(user.getId(), professorshipId);
    }

    @Transactional(readOnly = true)
    public List<NotificationDtos.SuggestedSubjectDto> getSuggestedSubjectsToFollow(User user) {
        String sql = """
            SELECT DISTINCT fs.code, fs.name,
                   (SELECT COUNT(*) FROM posts p WHERE p.subject_code = fs.code) AS posts_count,
                   (SELECT CASE
                               WHEN bool_or(a.is_cbc) THEN 'CBC'
                               WHEN bool_or(a.category = 'Materias Electivas') THEN 'ELECTIVA'
                               WHEN COUNT(a.id) > 0 THEN 'OBLIGATORIA'
                               ELSE 'OTRA'
                           END
                    FROM forum_subject_codes fsc2 JOIN academic_subjects a ON a.code = fsc2.code
                    WHERE fsc2.forum_subject_code = fs.code) AS category
            FROM academic_subject_courses asc_cur
            JOIN forum_subject_codes fsc ON fsc.code = asc_cur.subject_code
            JOIN forum_subjects fs ON fs.code = fsc.forum_subject_code
            WHERE asc_cur.user_id = ?
              AND asc_cur.state = 'IN_PROGRESS'
              AND NOT EXISTS (
                  SELECT 1 FROM followed_subjects fsub
                  WHERE fsub.user_id = asc_cur.user_id AND fsub.subject_code = fs.code
              )
              AND NOT EXISTS (
                  SELECT 1 FROM followed_professorships fprof
                  JOIN professorships pr ON pr.id = fprof.professorship_id
                  WHERE fprof.user_id = asc_cur.user_id AND pr.subject_code = fs.code
              )
            ORDER BY fs.name, fs.code
        """;
        return jdbcTemplate.query(sql, (rs, rowNum) -> new NotificationDtos.SuggestedSubjectDto(
                rs.getString("code"),
                rs.getString("name"),
                rs.getString("category"),
                rs.getInt("posts_count")
        ), user.getId());
    }

    @Transactional(readOnly = true)
    public List<NotificationDtos.FollowedSpaceDto> getFollowedSpaces(User user) {
        List<NotificationDtos.FollowedSpaceDto> list = new ArrayList<>();

        String subjectsSql = """
            SELECT fs.code, fs.name
            FROM followed_subjects fsub
            JOIN forum_subjects fs ON fs.code = fsub.subject_code
            WHERE fsub.user_id = ?
            ORDER BY fs.name
        """;
        List<NotificationDtos.FollowedSpaceDto> subs = jdbcTemplate.query(subjectsSql, (rs, rowNum) -> new NotificationDtos.FollowedSpaceDto(
                "SUBJECT",
                rs.getString("code"),
                null,
                rs.getString("name"),
                rs.getString("name"),
                "/foros/m/" + rs.getString("code")
        ), user.getId());
        list.addAll(subs);

        String profsSql = """
            SELECT pr.id, pr.name, pr.subject_code, fs.name AS subject_name
            FROM followed_professorships fprof
            JOIN professorships pr ON pr.id = fprof.professorship_id
            JOIN forum_subjects fs ON fs.code = pr.subject_code
            WHERE fprof.user_id = ?
            ORDER BY pr.name
        """;
        List<NotificationDtos.FollowedSpaceDto> profs = jdbcTemplate.query(profsSql, (rs, rowNum) -> new NotificationDtos.FollowedSpaceDto(
                "PROFESSORSHIP",
                rs.getString("subject_code"),
                rs.getLong("id"),
                rs.getString("name"),
                rs.getString("subject_name"),
                "/foros/c/" + rs.getLong("id")
        ), user.getId());
        list.addAll(profs);

        return list;
    }

    @Transactional
    public void notifyFollowersOfPost(Post post) {
        if (post == null || post.getSubject() == null) {
            return;
        }

        Set<Long> targetUserIds = new HashSet<>();

        String subjectCode = post.getSubject().getCode();
        List<Long> subjectFollowers = followedSubjectRepository.findFollowerUserIdsBySubjectCode(subjectCode);
        targetUserIds.addAll(subjectFollowers);

        if (post.getProfessorship() != null) {
            List<Long> profFollowers = followedProfessorshipRepository.findFollowerUserIdsByProfessorshipId(post.getProfessorship().getId());
            targetUserIds.addAll(profFollowers);
        }

        // Excluir al autor
        if (post.getAuthor() != null) {
            targetUserIds.remove(post.getAuthor().getId());
        }

        String entityName = post.getProfessorship() != null
                ? post.getProfessorship().getName()
                : post.getSubject().getName();

        String title = "Nueva publicación en " + entityName;
        String message = post.getTitle();
        String link = "/foros/p/" + post.getId();

        for (Long recipientId : targetUserIds) {
            userRepository.findById(recipientId).ifPresent(recipient -> {
                notifyUser(
                        recipient,
                        NotificationType.FOLLOWED_CONTENT,
                        title,
                        message,
                        link,
                        post.getAuthor(),
                        "post_" + post.getId(),
                        post,
                        null
                );
            });
        }
    }

    @Transactional
    public int checkUpcomingAgendaReminders(User user) {
        LocalDate today = LocalDate.now();
        List<UserEvent> events = userEventRepository.findAllByUserIdOrderByStartDateAscEndDateAsc(user.getId());
        int createdCount = 0;

        for (UserEvent event : events) {
            String category = event.getCategory() != null ? event.getCategory().trim().toUpperCase() : "";
            // No generar notificaciones para cursadas semanales regulares asignadas por el planificador
            if ("CURSADA".equals(category) || (event.getAcademicEvent() == null && ("CLASE".equals(category) || "CLASES".equals(category)))) {
                continue;
            }

            LocalDate start = event.getStartDate();
            if (start != null) {
                long daysUntil = java.time.temporal.ChronoUnit.DAYS.between(today, start);
                if (daysUntil == 7 || daysUntil == 5 || daysUntil == 3 || daysUntil == 1) {
                    String refId = "agenda_reminder_" + event.getId() + "_" + start + "_" + daysUntil + "d";
                    boolean alreadySent = notificationRepository.existsByUser_IdAndTypeAndReferenceId(
                            user.getId(),
                            NotificationType.ACADEMIC_REMINDER.name(),
                            refId
                    );

                    if (!alreadySent) {
                        String timeStr = event.getStartTime() != null ? " a las " + event.getStartTime() : "";
                        String milestoneText = switch ((int) daysUntil) {
                            case 7 -> "en 7 días";
                            case 5 -> "en 5 días";
                            case 3 -> "en 3 días";
                            case 1 -> "mañana";
                            default -> "próximamente";
                        };

                        String title = "Recordatorio de agenda (" + milestoneText + "): " + event.getTitle();
                        String message = (daysUntil == 1 ? "¡Mañana tenés un evento agendado!" : "Faltan " + daysUntil + " días para tu evento agendado")
                                + " (" + start + timeStr + ")"
                                + (event.getDescription() != null && !event.getDescription().isBlank() ? " · " + event.getDescription() : "");

                        Notification notif = notifyUser(
                                user,
                                NotificationType.ACADEMIC_REMINDER,
                                title,
                                message,
                                "/agenda?view=mine",
                                null,
                                refId,
                                null,
                                null
                        );
                        if (notif != null) {
                            createdCount++;
                        }
                    }
                }
            }
        }

        return createdCount;
    }

    private NotificationDtos.NotificationDto toDto(Notification n) {
        NotificationDtos.ActorDto actorDto = null;
        if (n.getActor() != null) {
            Long actorId = n.getActor().getId();
            String name = "Estudiante";
            String avatar = null;
            Optional<PersonalData> pd = personalDataRepository.findByUserId(actorId);
            if (pd.isPresent()) {
                PersonalData data = pd.get();
                String first = data.getFirstName();
                String last = data.getLastName();
                if (first != null && !first.isBlank()) {
                    name = (first + " " + (last != null ? last : "")).trim();
                }
                avatar = data.getAvatarUrl();
            }
            actorDto = new NotificationDtos.ActorDto(actorId, name, avatar);
        }

        NotificationDtos.PostRef postRef = null;
        if (n.getPost() != null) {
            postRef = new NotificationDtos.PostRef(n.getPost().getId(), n.getPost().getTitle());
        }

        String effectiveLink = n.getLinkUrl();
        if ((effectiveLink == null || effectiveLink.isBlank()) && n.getPost() != null) {
            effectiveLink = "/foros/p/" + n.getPost().getId();
        }

        return new NotificationDtos.NotificationDto(
                n.getId(),
                n.getType(),
                n.getTitle(),
                n.getMessage(),
                effectiveLink,
                actorDto,
                postRef,
                n.getReferenceId(),
                n.isRead(),
                n.getCreatedAt()
        );
    }
}
