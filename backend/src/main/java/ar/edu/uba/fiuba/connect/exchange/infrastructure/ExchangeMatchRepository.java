package ar.edu.uba.fiuba.connect.exchange.infrastructure;

import ar.edu.uba.fiuba.connect.exchange.domain.ExchangeMatchEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface ExchangeMatchRepository extends JpaRepository<ExchangeMatchEntity, Long> {

    Optional<ExchangeMatchEntity> findByRequestA_IdOrRequestB_Id(Long requestAId, Long requestBId);
}
