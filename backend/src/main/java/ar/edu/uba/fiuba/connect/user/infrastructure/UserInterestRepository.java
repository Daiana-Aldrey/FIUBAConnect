package ar.edu.uba.fiuba.connect.user.infrastructure;

import ar.edu.uba.fiuba.connect.user.domain.UserInterest;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface UserInterestRepository extends JpaRepository<UserInterest, Long> {
    List<UserInterest> findByUserId(Long userId);

    // Borra en el momento (no al flush) para poder volver a insertar los mismos intereses sin chocar con el UNIQUE
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("delete from UserInterest i where i.user.id = :userId")
    void deleteByUserId(@Param("userId") Long userId);
}
