import { useEffect, useRef, useState } from 'react';
import { useLocation } from 'react-router-dom';
import { HomeIcon } from '../Icons';
import ChatInput, { type ChatInputHandle } from './ChatInput';
import { EmptyState, MessageList } from './MessageList';
import { useAssistantChat } from './useAssistantChat';
import '../../styles/home.css';
import '../../styles/assistant.css';

/** Panel flotante del asistente académico, accesible desde el botón verde inferior derecho. */
export default function AssistantWidget() {
  const [open, setOpen] = useState(false);
  const [showConfirmClear, setShowConfirmClear] = useState(false);
  const { messages, pending, send, retry, clear } = useAssistantChat();
  const inputRef = useRef<ChatInputHandle>(null);
  const fabRef = useRef<HTMLButtonElement>(null);
  const trashBtnRef = useRef<HTMLButtonElement>(null);
  const cancelClearBtnRef = useRef<HTMLButtonElement>(null);
  const confirmClearBtnRef = useRef<HTMLButtonElement>(null);
  const scrollContainerRef = useRef<HTMLDivElement>(null);
  const { pathname, search } = useLocation();
  const routeKey = `${pathname}${search}`;
  const prevRouteRef = useRef(routeKey);
  const shouldRestoreFocusRef = useRef(false);

  useEffect(() => {
    if (prevRouteRef.current !== routeKey) {
      prevRouteRef.current = routeKey;
      shouldRestoreFocusRef.current = false;
      setShowConfirmClear(false);
      setOpen(false);
    }
  }, [routeKey]);

  useEffect(() => {
    if (!open) {
      if (shouldRestoreFocusRef.current) {
        shouldRestoreFocusRef.current = false;
        requestAnimationFrame(() => fabRef.current?.focus());
      }
      return;
    }
    const frame = requestAnimationFrame(() => inputRef.current?.focus());
    return () => cancelAnimationFrame(frame);
  }, [open]);

  useEffect(() => {
    if (!open) return;
    const frame = showConfirmClear
      ? requestAnimationFrame(() => cancelClearBtnRef.current?.focus())
      : undefined;
    const onKeyDown = (event: KeyboardEvent) => {
      if (showConfirmClear && event.key === 'Tab') {
        event.preventDefault();
        const next = document.activeElement === cancelClearBtnRef.current
          ? confirmClearBtnRef.current
          : cancelClearBtnRef.current;
        next?.focus();
        return;
      }
      if (event.key !== 'Escape') return;
      if (showConfirmClear) {
        setShowConfirmClear(false);
        requestAnimationFrame(() => trashBtnRef.current?.focus());
        return;
      }
      shouldRestoreFocusRef.current = true;
      setOpen(false);
    };
    document.addEventListener('keydown', onKeyDown);
    return () => {
      if (frame !== undefined) cancelAnimationFrame(frame);
      document.removeEventListener('keydown', onKeyDown);
    };
  }, [open, showConfirmClear]);

  function closePanel() {
    shouldRestoreFocusRef.current = true;
    setShowConfirmClear(false);
    setOpen(false);
  }

  function pick(question: string) {
    send(question);
    inputRef.current?.focus();
  }

  function requestClearChat() {
    setShowConfirmClear(true);
  }

  function cancelClearChat() {
    setShowConfirmClear(false);
    requestAnimationFrame(() => trashBtnRef.current?.focus());
  }

  function confirmClearChat() {
    setShowConfirmClear(false);
    clear();
    requestAnimationFrame(() => inputRef.current?.focus());
  }

  function scrollToTop() {
    scrollContainerRef.current?.scrollTo({ top: 0, behavior: 'smooth' });
  }

  function scrollToBottom() {
    const el = scrollContainerRef.current;
    if (!el) return;
    el.scrollTo({ top: el.scrollHeight, behavior: 'smooth' });
  }

  const hasConversation = messages.length > 0 || pending;

  return (
    <>
      {open && (
        <section
          id="assistant-floating-panel"
          className="assistant-panel"
          aria-label="Asistente académico"
        >
          <header className="assistant-panel__header">
            <div className="assistant-panel__title">
              <span className="assistant-panel__badge" aria-hidden="true">
                <HomeIcon name="sparkle" size={15} />
              </span>
              <div className="assistant-panel__heading">
                <h2>Asistente académico</h2>
              </div>
            </div>
            <div className="assistant-panel__actions">
              <button
                ref={trashBtnRef}
                type="button"
                className="assistant-panel__icon-btn assistant-panel__trash"
                aria-label="Eliminar chat"
                title="Eliminar chat"
                disabled={!hasConversation}
                onClick={requestClearChat}
              >
                <HomeIcon name="trash" size={14} />
              </button>
              <button
                type="button"
                className="assistant-panel__icon-btn assistant-panel__close"
                aria-label="Cerrar asistente"
                title="Cerrar"
                onClick={closePanel}
              >
                <HomeIcon name="close" size={15} />
              </button>
            </div>
          </header>

          <div className="assistant-chat__body">
            <div
              ref={scrollContainerRef}
              className="assistant-chat__scroll"
            >
              {messages.length === 0 && !pending
                ? <EmptyState onPick={pick} disabled={pending} />
                : <MessageList messages={messages} pending={pending} onRetry={retry} />}
            </div>

            {hasConversation && (
              <div className="assistant-scroll-controls" aria-label="Controles de desplazamiento del chat">
                <button
                  type="button"
                  className="assistant-scroll-btn"
                  aria-label="Ir al inicio del chat"
                  title="Ir al inicio del chat"
                  onClick={scrollToTop}
                >
                  <HomeIcon name="arrow-up" size={15} />
                </button>
                <button
                  type="button"
                  className="assistant-scroll-btn"
                  aria-label="Ir al final del chat"
                  title="Ir al final del chat"
                  onClick={scrollToBottom}
                >
                  <HomeIcon name="arrow-down" size={15} />
                </button>
              </div>
            )}
          </div>

          <ChatInput ref={inputRef} onSend={send} disabled={pending} />

          <p className="assistant-disclaimer">
            El asistente solo usa contenido publicado en FIUBA Connect. Verificá siempre las fuentes citadas.
          </p>
        </section>
      )}

      {!open && (
        <button
          ref={fabRef}
          className="app-assistant"
          type="button"
          aria-label="Abrir asistente académico"
          aria-expanded={false}
          aria-controls="assistant-floating-panel"
          title="Asistente académico"
          onClick={() => setOpen(true)}
        >
          <HomeIcon name="sparkle" size={22} />
        </button>
      )}

      {open && showConfirmClear && (
        <div
          className="assistant-modal-backdrop"
          role="presentation"
          onMouseDown={cancelClearChat}
        >
          <div
            className="assistant-modal-card"
            role="alertdialog"
            aria-modal="true"
            aria-labelledby="assistant-clear-chat-title"
            aria-describedby="assistant-clear-chat-desc"
            onMouseDown={(e) => e.stopPropagation()}
          >
            <header>
              <div className="assistant-modal-icon-badge" aria-hidden="true">
                <HomeIcon name="trash" size={20} />
              </div>
              <h2 id="assistant-clear-chat-title">¿Eliminar el chat?</h2>
            </header>
            <p id="assistant-clear-chat-desc">
              Esta acción no se puede deshacer. Se borrarán permanentemente todos los
              mensajes de esta conversación.
            </p>
            <div className="assistant-modal-actions">
              <button
                ref={cancelClearBtnRef}
                type="button"
                className="assistant-modal-cancel-btn"
                onClick={cancelClearChat}
              >
                Cancelar
              </button>
              <button
                ref={confirmClearBtnRef}
                type="button"
                className="assistant-modal-confirm-btn"
                onClick={confirmClearChat}
              >
                <HomeIcon name="trash" size={15} />
                Sí, eliminar chat
              </button>
            </div>
          </div>
        </div>
      )}
    </>
  );
}
