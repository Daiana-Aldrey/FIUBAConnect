import PageHeading from '../components/PageHeading';
import { useEffect, useRef, useState, useCallback, useMemo } from 'react';
import { Link, useParams, useNavigate } from 'react-router-dom';
import { HomeIcon } from '../components/Icons';
import { renderWithForumLinks } from '../components/forum/forumLinks';
import {
  chatApi,
  type ConversationSummaryDTO,
  type MessageDTO,
} from '../api/chat';
import '../styles/chat.css';

const MESSAGES_POLL_MS = 3500;
/** La lista de conversaciones se refresca cada 4 consultas de mensajes (~14 s). */
const CONVERSATIONS_EVERY_TICKS = 4;

function sameMessages(a: MessageDTO[], b: MessageDTO[]) {
  if (a.length !== b.length) return false;
  return a.every((m, i) => m.id === b[i].id && m.readAt === b[i].readAt && m.content === b[i].content);
}

export default function ChatPage() {
  const { conversationId } = useParams<{ conversationId?: string }>();
  const navigate = useNavigate();

  const [conversations, setConversations] = useState<ConversationSummaryDTO[]>([]);
  const [selectedId, setSelectedId] = useState<number | null>(
    conversationId ? Number(conversationId) : null
  );
  const [messages, setMessages] = useState<MessageDTO[]>([]);
  const [loadingConversations, setLoadingConversations] = useState(true);
  const [loadingMessages, setLoadingMessages] = useState(false);
  const [sending, setSending] = useState(false);
  const [inputText, setInputText] = useState('');
  const [searchTerm, setSearchTerm] = useState('');
  const [error, setError] = useState<string | null>(null);

  const messagesEndRef = useRef<HTMLDivElement>(null);

  const scrollToBottom = useCallback((smooth = true) => {
    messagesEndRef.current?.scrollIntoView({ behavior: smooth ? 'smooth' : 'auto' });
  }, []);

  // Cargar lista de conversaciones
  const loadConversations = useCallback(async (selectFirstIfNone = false) => {
    try {
      const data = await chatApi.getConversations();
      setConversations(data);
      if (selectFirstIfNone && data.length > 0 && !selectedId) {
        setSelectedId(data[0].id);
        navigate(`/conexiones/chat/${data[0].id}`, { replace: true });
      }
    } catch (err: any) {
      console.error('Error cargando conversaciones:', err);
    } finally {
      setLoadingConversations(false);
    }
  }, [selectedId, navigate]);

  // Cargar mensajes de la conversación activa
  const loadMessages = useCallback(async (convId: number, isInitial = false) => {
    if (isInitial) setLoadingMessages(true);
    try {
      const page = await chatApi.getMessages(convId, null, 50);
      setMessages((prev) => {
        // Si no cambió nada se conserva el estado anterior y no se vuelve a renderizar la lista
        if (!isInitial && sameMessages(prev, page.messages)) return prev;
        const hasNew = page.messages.length > prev.length;
        if (hasNew && !isInitial) {
          setTimeout(() => scrollToBottom(true), 50);
        }
        return page.messages;
      });
      // Marcar como leído solo si hay mensajes recibidos sin leer (evita un PUT en cada consulta)
      if (page.messages.some((m) => !m.isMine && !m.readAt)) {
        chatApi.markAsRead(convId)
          .then(() => setConversations((prev) => prev.map((c) => (c.id === convId ? { ...c, unreadCount: 0 } : c))))
          .catch(() => {});
      }
      if (isInitial) {
        setTimeout(() => scrollToBottom(false), 50);
      }
    } catch (err: any) {
      setError(err.message || 'Error al cargar mensajes');
    } finally {
      if (isInitial) setLoadingMessages(false);
    }
  }, [scrollToBottom]);

  // Sincronizar parámetro de ruta con ID seleccionado
  useEffect(() => {
    if (conversationId) {
      const id = Number(conversationId);
      if (!isNaN(id) && id !== selectedId) {
        setSelectedId(id);
      }
    }
  }, [conversationId, selectedId]);

  // Carga inicial de conversaciones
  useEffect(() => {
    loadConversations(true);
  }, []);

  // Al cambiar la conversación seleccionada, cargar sus mensajes
  useEffect(() => {
    if (selectedId) {
      loadMessages(selectedId, true);
    } else {
      setMessages([]);
    }
  }, [selectedId, loadMessages]);

  // Polling: los mensajes de la conversación abierta cada 3.5 s y la lista de conversaciones
  // cada ~15 s. Se pausa con la pestaña oculta y refresca todo apenas vuelve a estar visible.
  useEffect(() => {
    if (!selectedId) return;

    let ticks = 0;
    const tick = () => {
      if (document.hidden) return;
      ticks += 1;
      loadMessages(selectedId, false);
      if (ticks % CONVERSATIONS_EVERY_TICKS === 0) loadConversations(false);
    };
    const onVisibility = () => {
      if (document.hidden) return;
      ticks = 0;
      loadMessages(selectedId, false);
      loadConversations(false);
    };

    const interval = setInterval(tick, MESSAGES_POLL_MS);
    document.addEventListener('visibilitychange', onVisibility);

    return () => {
      clearInterval(interval);
      document.removeEventListener('visibilitychange', onVisibility);
    };
  }, [selectedId, loadMessages, loadConversations]);

  // Conversación seleccionada actual
  const currentConversation = useMemo(() => {
    return conversations.find((c) => c.id === selectedId) || null;
  }, [conversations, selectedId]);

  // Filtrado de conversaciones
  const filteredConversations = useMemo(() => {
    if (!searchTerm.trim()) return conversations;
    const term = searchTerm.toLowerCase();
    return conversations.filter(
      (c) =>
        c.otherUser.name.toLowerCase().includes(term) ||
        (c.otherUser.careerName && c.otherUser.careerName.toLowerCase().includes(term))
    );
  }, [conversations, searchTerm]);

  // Enviar mensaje
  async function handleSendMessage(e?: React.FormEvent) {
    if (e) e.preventDefault();
    if (!selectedId || !inputText.trim() || sending) return;

    const textToSend = inputText.trim();
    setInputText('');
    setSending(true);
    setError(null);

    try {
      const newMsg = await chatApi.sendMessage(selectedId, textToSend);
      setMessages((prev) => [...prev, newMsg]);
      setTimeout(() => scrollToBottom(true), 50);
      loadConversations(false);
    } catch (err: any) {
      setError(err.message || 'No se pudo enviar el mensaje.');
      setInputText(textToSend); // restaurar si falló
    } finally {
      setSending(false);
    }
  }

  function handleKeyDown(e: React.KeyboardEvent<HTMLInputElement>) {
    if (e.key === 'Enter' && !e.shiftKey) {
      e.preventDefault();
      handleSendMessage();
    }
  }

  function handleSelectConversation(id: number) {
    setSelectedId(id);
    navigate(`/conexiones/chat/${id}`);
  }

  // Helpers de formato de hora y fecha
  function formatTime(iso: string) {
    const d = new Date(iso);
    return d.toLocaleTimeString('es-AR', { hour: '2-digit', minute: '2-digit', hour12: false });
  }

  function formatRelativeDate(iso: string) {
    const d = new Date(iso);
    const now = new Date();
    const isToday = d.toDateString() === now.toDateString();
    if (isToday) return formatTime(iso);

    const yesterday = new Date();
    yesterday.setDate(now.getDate() - 1);
    if (d.toDateString() === yesterday.toDateString()) return 'Ayer';

    return d.toLocaleDateString('es-AR', { day: '2-digit', month: '2-digit', year: 'numeric' });
  }

  function formatMessageDateTime(iso: string) {
    const d = new Date(iso);
    const dateStr = d.toLocaleDateString('es-AR', { day: '2-digit', month: '2-digit', year: 'numeric' });
    const timeStr = d.toLocaleTimeString('es-AR', { hour: '2-digit', minute: '2-digit', hour12: false });
    return `${dateStr} · ${timeStr} hs`;
  }

  function formatDateSeparator(iso: string) {
    const d = new Date(iso);
    const day = d.getDate();
    const month = d.toLocaleDateString('es-AR', { month: 'long' });
    const year = d.getFullYear();
    return `Mensajes ordenados cronológicamente - ${day} de ${month} de ${year}`;
  }

  function getInitials(name: string) {
    if (!name) return 'U';
    const parts = name.trim().split(/\s+/);
    if (parts.length >= 2) {
      return (parts[0][0] + parts[parts.length - 1][0]).toUpperCase();
    }
    return parts[0][0].toUpperCase();
  }

  return (
    <section className="messages-page" aria-labelledby="messages-title">
      <PageHeading id="messages-title" eyebrow="Tu comunidad" title="Mis mensajes"
        description="Conversá con tus conexiones y coordiná tu cursada." />
      <div className="chat-page" aria-label="Mensajería de conexiones">
      {/* PANEL IZQUIERDO: Conexiones & Chats */}
      <aside className="chat-sidebar" aria-labelledby="chat-sidebar-title">
        <div className="chat-sidebar__header">
          <h2 id="chat-sidebar-title" className="chat-sidebar__title">
            Mis conexiones <span className="chat-sidebar__count">({filteredConversations.length})</span>
          </h2>
          <div className="chat-search">
            <span className="chat-search__icon">
              <HomeIcon name="search" size={16} />
            </span>
            <input
              type="search"
              className="chat-search__input"
              placeholder="Filtrar conexiones..."
              value={searchTerm}
              onChange={(e) => setSearchTerm(e.target.value)}
              aria-label="Filtrar conexiones por nombre"
            />
          </div>
        </div>

        <div className="chat-conversations-list" role="list">
          {loadingConversations ? (
            <div className="chat-empty-sidebar">Cargando conversaciones...</div>
          ) : filteredConversations.length === 0 ? (
            <div className="chat-empty-sidebar">
              <p>No se encontraron conversaciones activas.</p>
            </div>
          ) : (
            filteredConversations.map((conv) => {
              const isSelected = conv.id === selectedId;

              return (
                <div
                  key={conv.id}
                  role="button"
                  tabIndex={0}
                  className={`chat-conversation-item ${isSelected ? 'chat-conversation-item--active' : ''}`}
                  onClick={() => handleSelectConversation(conv.id)}
                  onKeyDown={(e) => {
                    if (e.key === 'Enter' || e.key === ' ') {
                      e.preventDefault();
                      handleSelectConversation(conv.id);
                    }
                  }}
                  aria-selected={isSelected}
                >
                  <div className="chat-conversation-item__top">
                    <div className="chat-conversation-item__user">
                      <div className="chat-avatar" aria-hidden="true">
                        {conv.otherUser.avatarUrl ? (
                          <img src={conv.otherUser.avatarUrl} alt="" />
                        ) : (
                          getInitials(conv.otherUser.name)
                        )}
                      </div>
                      <span className="chat-conversation-item__name">{conv.otherUser.name}</span>
                    </div>
                    {conv.lastMessage && (
                      <span className="chat-conversation-item__time">
                        {formatRelativeDate(conv.lastMessage.createdAt)}
                      </span>
                    )}
                  </div>

                  <p className="chat-conversation-item__snippet">
                    {conv.lastMessage?.content || 'Sin mensajes previos'}
                  </p>

                  {conv.unreadCount > 0 && (
                    <div className="chat-conversation-item__footer">
                      <span className="chat-unread-pill">{conv.unreadCount}</span>
                    </div>
                  )}
                </div>
              );
            })
          )}
        </div>
      </aside>

      {/* PANEL DERECHO: Ventana de Conversación */}
      <main className="chat-window" aria-label="Ventana de chat">
        {currentConversation ? (
          <>
            {/* Header del Chat */}
            <header className="chat-window__header">
              <Link
                to={`/perfil/${currentConversation.otherUser.id}`}
                className="chat-window__user-info"
                style={{ textDecoration: 'none', color: 'inherit' }}
                title="Ver perfil"
              >
                <div className="chat-avatar" aria-hidden="true">
                  {currentConversation.otherUser.avatarUrl ? (
                    <img src={currentConversation.otherUser.avatarUrl} alt="" />
                  ) : (
                    getInitials(currentConversation.otherUser.name)
                  )}
                </div>
                <div>
                  <h1 className="chat-window__name">{currentConversation.otherUser.name}</h1>
                  <div className="chat-window__subtitle">
                    {currentConversation.otherUser.careerName || 'Conexión académica'}
                  </div>
                </div>
              </Link>

            </header>

            {/* Historial de Mensajes */}
            <div className="chat-window__body">
              {loadingMessages ? (
                <div className="chat-window__empty-state">
                  <p>Cargando mensajes...</p>
                </div>
              ) : messages.length === 0 ? (
                <div className="chat-window__empty-state">
                  <p>Aún no hay mensajes en esta conversación.</p>
                  {currentConversation.canReply && (
                    <p>Enviá un mensaje para coordinar actividades académicas.</p>
                  )}
                </div>
              ) : (
                <>
                  <div className="chat-date-separator">
                    {formatDateSeparator(messages[0].createdAt)}
                  </div>

                  {messages.map((msg) => {
                    return (
                      <article
                        key={msg.id}
                        className={`chat-bubble ${
                          msg.isMine ? 'chat-bubble--outgoing' : 'chat-bubble--incoming'
                        }`}
                      >
                        <header className="chat-bubble__meta">
                          {msg.isMine ? (
                            <span className="chat-bubble__author">{msg.senderName}</span>
                          ) : (
                            <Link
                              to={`/perfil/${msg.senderId}`}
                              className="chat-bubble__author"
                              style={{ textDecoration: 'none', color: 'inherit', fontWeight: 700 }}
                              title="Ver perfil del estudiante"
                            >
                              {msg.senderName}
                            </Link>
                          )}
                          <span className="chat-bubble__time">
                            {formatMessageDateTime(msg.createdAt)}
                            {msg.isMine && ' · Entregado ✓✓'}
                          </span>
                        </header>
                        <p className="chat-bubble__text">{renderWithForumLinks(msg.content)}</p>
                      </article>
                    );
                  })}
                </>
              )}
              <div ref={messagesEndRef} />
            </div>

            {/* Barra de Entrada / Envío */}
            <footer
              className={`chat-window__footer ${
                !currentConversation.canReply ? 'chat-window__footer--disabled' : ''
              }`}
            >
              {error && (
                <div
                  style={{
                    color: 'var(--color-error, #8a2d22)',
                    fontSize: 13,
                    width: '100%',
                    marginBottom: 8,
                  }}
                  role="alert"
                >
                  {error}
                </div>
              )}

              {currentConversation.canReply ? (
                <form
                  onSubmit={handleSendMessage}
                  style={{ display: 'flex', gap: 12, width: '100%', alignItems: 'center' }}
                >
                  <input
                    type="text"
                    className="chat-input"
                    placeholder="Escribe algo..."
                    value={inputText}
                    onChange={(e) => setInputText(e.target.value)}
                    onKeyDown={handleKeyDown}
                    maxLength={2000}
                    disabled={sending}
                    aria-label="Escribe tu mensaje"
                  />
                  <button
                    type="submit"
                    className="chat-send-btn"
                    disabled={sending || !inputText.trim()}
                  >
                    {sending ? 'Enviando...' : 'Enviar mensaje'}
                  </button>
                </form>
              ) : (
                <div style={{ display: 'flex', gap: 12, width: '100%', alignItems: 'center' }}>
                  <input
                    type="text"
                    className="chat-input"
                    value=""
                    placeholder="Esta conversación es de solo lectura porque ya no están conectados."
                    disabled
                    aria-label="Mensajería deshabilitada"
                  />
                  <button type="button" className="chat-send-btn" disabled>
                    Enviar mensaje
                  </button>
                </div>
              )}
            </footer>
          </>
        ) : (
          <div className="chat-window__empty-state" style={{ marginTop: 'auto', marginBottom: 'auto' }}>
            <HomeIcon name="message" size={40} />
            <h3>Ninguna conversación seleccionada</h3>
            <p>Seleccioná una conexión del panel izquierdo para comenzar a chatear.</p>
          </div>
        )}
      </main>
      </div>
    </section>
  );
}
