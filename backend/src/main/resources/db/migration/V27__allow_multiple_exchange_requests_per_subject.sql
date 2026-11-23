DROP INDEX IF EXISTS uq_exchange_active_request;

-- Permite publicar múltiples solicitudes activas por materia y período
-- (distintas comisiones destino desde la misma comisión actual), evitando
-- duplicar exactamente el mismo par origen -> destino.
CREATE UNIQUE INDEX uq_exchange_active_request_route
    ON exchange_requests (user_id, subject_id, academic_period_id, from_section_id, to_section_id)
    WHERE status IN ('PENDING', 'MATCHED', 'ACCEPTED');
