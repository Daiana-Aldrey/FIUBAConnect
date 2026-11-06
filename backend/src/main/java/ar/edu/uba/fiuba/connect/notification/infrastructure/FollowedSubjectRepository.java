package ar.edu.uba.fiuba.connect.notification.infrastructure;

import ar.edu.uba.fiuba.connect.notification.domain.FollowedSubject;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface FollowedSubjectRepository extends JpaRepository<FollowedSubject, FollowedSubject.FollowedSubjectId> {

    List<FollowedSubject> findByUserId(Long userId);

    boolean existsByUserIdAndSubjectCode(Long userId, String subjectCode);

    void deleteByUserIdAndSubjectCode(Long userId, String subjectCode);

    @Query("SELECT f.userId FROM FollowedSubject f WHERE f.subjectCode = :subjectCode")
    List<Long> findFollowerUserIdsBySubjectCode(@Param("subjectCode") String subjectCode);
}
