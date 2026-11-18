package ar.edu.uba.fiuba.connect.user.infrastructure;

import ar.edu.uba.fiuba.connect.user.domain.PersonalData;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface PersonalDataRepository extends JpaRepository<PersonalData, Long> {

    Optional<PersonalData> findByUserId(Long userId);

    @Query("SELECT pd FROM PersonalData pd WHERE pd.user.googleId = :googleId")
    Optional<PersonalData> findByUserGoogleId(@Param("googleId") String googleId);

    @Query("SELECT pd FROM PersonalData pd JOIN FETCH pd.user WHERE pd.user.googleId = :googleId")
    Optional<PersonalData> findWithUserByUserGoogleId(@Param("googleId") String googleId);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("UPDATE PersonalData pd SET pd.avatarUrl = :avatarUrl " +
           "WHERE pd.user.id = (SELECT u.id FROM User u WHERE u.googleId = :googleId)")
    int updateAvatarUrlByGoogleId(@Param("googleId") String googleId, @Param("avatarUrl") String avatarUrl);
}
