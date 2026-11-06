-- V13: Tablas de conexiones, solicitudes, bloqueos y extensión de notificaciones

-- 1. Estado de cuenta de usuario
ALTER TABLE users ADD COLUMN IF NOT EXISTS account_status VARCHAR(20) NOT NULL DEFAULT 'ACTIVE'
    CHECK (account_status IN ('ACTIVE', 'SUSPENDED', 'DISABLED', 'DELETED'));

CREATE INDEX IF NOT EXISTS idx_users_account_status ON users (account_status);

-- 2. Solicitudes de conexión
CREATE TABLE IF NOT EXISTS connection_requests (
    id              BIGSERIAL PRIMARY KEY,
    from_user_id    BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    to_user_id      BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    status          VARCHAR(20) NOT NULL DEFAULT 'PENDING'
                        CHECK (status IN ('PENDING', 'ACCEPTED', 'REJECTED', 'CANCELLED')),
    created_at      TIMESTAMPTZ NOT NULL DEFAULT now(),
    resolved_at     TIMESTAMPTZ,
    CONSTRAINT connection_requests_no_self CHECK (from_user_id <> to_user_id)
);

-- Índice único parcial para solicitudes pendientes (una por par ordenado)
CREATE UNIQUE INDEX IF NOT EXISTS uq_conn_req_pending_pair
    ON connection_requests (LEAST(from_user_id, to_user_id), GREATEST(from_user_id, to_user_id))
    WHERE status = 'PENDING';

-- Índice para detectar solicitud inversa pendiente
CREATE INDEX IF NOT EXISTS idx_conn_req_inverse_lookup
    ON connection_requests (to_user_id, from_user_id, status)
    WHERE status = 'PENDING';

-- Índices para listados
CREATE INDEX IF NOT EXISTS idx_conn_req_from_user ON connection_requests (from_user_id, created_at DESC);
CREATE INDEX IF NOT EXISTS idx_conn_req_to_user ON connection_requests (to_user_id, created_at DESC);

-- 3. Conexiones establecidas (par único sin importar orden)
CREATE TABLE IF NOT EXISTS user_connections (
    id              BIGSERIAL PRIMARY KEY,
    user_a_id       BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    user_b_id       BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT user_connections_no_self CHECK (user_a_id <> user_b_id)
);

-- Índice único para par de usuarios (ordenado)
CREATE UNIQUE INDEX IF NOT EXISTS uq_user_connections_pair
    ON user_connections (LEAST(user_a_id, user_b_id), GREATEST(user_a_id, user_b_id));

CREATE INDEX IF NOT EXISTS idx_user_conn_user_a ON user_connections (user_a_id);
CREATE INDEX IF NOT EXISTS idx_user_conn_user_b ON user_connections (user_b_id);

-- 4. Bloqueos entre usuarios
CREATE TABLE IF NOT EXISTS user_blocks (
    id              BIGSERIAL PRIMARY KEY,
    blocker_id      BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    blocked_id      BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT user_blocks_no_self CHECK (blocker_id <> blocked_id),
    CONSTRAINT user_blocks_unique UNIQUE (blocker_id, blocked_id)
);

CREATE INDEX IF NOT EXISTS idx_user_blocks_blocker ON user_blocks (blocker_id);
CREATE INDEX IF NOT EXISTS idx_user_blocks_blocked ON user_blocks (blocked_id);

-- 5. Extender tipos de notificación
ALTER TABLE notifications DROP CONSTRAINT IF EXISTS notifications_type_check;
ALTER TABLE notifications ADD CONSTRAINT notifications_type_check
    CHECK (type IN ('POST_COMMENTED', 'CONNECTION_REQUEST', 'CONNECTION_ACCEPTED', 'CONNECTION_REJECTED'));

-- Para notificaciones de conexión: post_id y comment_id pueden ser NULL
ALTER TABLE notifications ALTER COLUMN post_id DROP NOT NULL;
ALTER TABLE notifications ALTER COLUMN comment_id DROP NOT NULL;

-- 6. Tabla de cooldowns tras rechazo (para política de espera configurable)
CREATE TABLE IF NOT EXISTS connection_rejection_cooldowns (
    id              BIGSERIAL PRIMARY KEY,
    requester_id    BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    target_id       BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    rejected_at     TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT connection_cooldown_unique UNIQUE (requester_id, target_id)
);

CREATE INDEX IF NOT EXISTS idx_conn_cooldown_requester ON connection_rejection_cooldowns (requester_id);