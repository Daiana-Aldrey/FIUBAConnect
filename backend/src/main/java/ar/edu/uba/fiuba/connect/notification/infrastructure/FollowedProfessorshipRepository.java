package ar.edu.uba.fiuba.connect.notification.infrastructure;

import ar.edu.uba.fiuba.connect.notification.domain.FollowedProfessorship;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface FollowedProfessorshipRepository extends JpaRepository<FollowedProfessorship, FollowedProfessorship.FollowedProfessorshipId> {

    List<FollowedProfessorship> findByUserId(Long userId);

    boolean existsByUserIdAndProfessorshipId(Long userId, Long professorshipId);

    void deleteByUserIdAndProfessorshipId(Long userId, Long professorshipId);

    @Query("SELECT f.userId FROM FollowedProfessorship f WHERE f.professorshipId = :professorshipId")
    List<Long> findFollowerUserIdsByProfessorshipId(@Param("professorshipId") Long professorshipId);
}
