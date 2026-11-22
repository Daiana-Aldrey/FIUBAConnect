package ar.edu.uba.fiuba.connect.exchange.infrastructure;

import ar.edu.uba.fiuba.connect.exchange.domain.ExchangeRequestEntity;
import ar.edu.uba.fiuba.connect.exchange.domain.ExchangeStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface ExchangeRequestRepository extends JpaRepository<ExchangeRequestEntity, Long> {

    List<ExchangeRequestEntity> findByUser_IdOrderByCreatedAtDesc(Long userId);

    Optional<ExchangeRequestEntity> findByIdAndUser_GoogleId(Long id, String googleId);

    List<ExchangeRequestEntity> findByUser_IdAndSubject_IdAndAcademicPeriod_IdAndStatusIn(
            Long userId, Long subjectId, Long academicPeriodId, Collection<ExchangeStatus> statuses);

    @Query("""
            select request
            from ExchangeRequestEntity request
            where request.subject.id = :subjectId
              and request.academicPeriod.id = :academicPeriodId
              and request.status = :status
              and request.fromSection.id = :fromSectionId
              and request.toSection.id = :toSectionId
              and request.user.id <> :userId
            order by request.createdAt asc
            """)
    List<ExchangeRequestEntity> findInverse(
            @Param("subjectId") Long subjectId,
            @Param("academicPeriodId") Long academicPeriodId,
            @Param("status") ExchangeStatus status,
            @Param("fromSectionId") Long fromSectionId,
            @Param("toSectionId") Long toSectionId,
            @Param("userId") Long userId);

    /**
     * Serializa las publicaciones de una misma materia y período para que dos
     * personas no creen solicitudes inversas al mismo tiempo sin verse.
     * El lock se libera solo al terminar la transacción.
     */
    @Query(value = """
            select count(*)
            from (select pg_advisory_xact_lock(hashtext(:key)::bigint)) locked
            """, nativeQuery = true)
    Long lockSubjectPeriod(@Param("key") String key);
}
