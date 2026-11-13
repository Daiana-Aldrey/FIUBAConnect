-- V19: Sistema de mensajería privada entre conexiones

-- 1. Tabla de Conversaciones (1 a 1 entre usuarios conectados)
CREATE TABLE IF NOT EXISTS conversations (
    id                  BIGSERIAL PRIMARY KEY,
    user_a_id           BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    user_b_id           BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    last_message_at     TIMESTAMPTZ,
    last_message_text   VARCHAR(255),
    context_label       VARCHAR(100) DEFAULT 'CONEXIÓN DIRECTA',
    created_at          TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at          TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT conversations_no_self CHECK (user_a_id <> user_b_id),
    CONSTRAINT chk_conversations_user_order CHECK (user_a_id < user_b_id),
    CONSTRAINT uq_conversations_pair UNIQUE (user_a_id, user_b_id)
);

-- Índices para optimizar la bandeja de entrada ordenada por actividad reciente
CREATE INDEX IF NOT EXISTS idx_conversations_user_a_activity 
    ON conversations (user_a_id, last_message_at DESC NULLS LAST);

CREATE INDEX IF NOT EXISTS idx_conversations_user_b_activity 
    ON conversations (user_b_id, last_message_at DESC NULLS LAST);


-- 2. Tabla de Mensajes
CREATE TABLE IF NOT EXISTS messages (
    id                  BIGSERIAL PRIMARY KEY,
    conversation_id     BIGINT NOT NULL REFERENCES conversations(id) ON DELETE CASCADE,
    sender_id           BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    content             TEXT NOT NULL,
    read_at             TIMESTAMPTZ NULL,
    created_at          TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT chk_messages_content_not_empty CHECK (btrim(content) <> ''),
    CONSTRAINT chk_messages_content_length CHECK (length(content) <= 2000)
);

-- Índices para optimizar consultas de mensajes
CREATE INDEX IF NOT EXISTS idx_messages_conversation_history 
    ON messages (conversation_id, created_at ASC, id ASC);

CREATE INDEX IF NOT EXISTS idx_messages_conversation_cursor 
    ON messages (conversation_id, id DESC);

CREATE INDEX IF NOT EXISTS idx_messages_unread_count 
    ON messages (conversation_id, sender_id) 
    WHERE read_at IS NULL;

CREATE INDEX IF NOT EXISTS idx_messages_sender 
    ON messages (sender_id);
