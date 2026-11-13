import { useRef } from 'react';
import HomeIcon from '../components/HomeIcon';
import ChatInput, { type ChatInputHandle } from '../components/assistant/ChatInput';
import { EmptyState, MessageList } from '../components/assistant/MessageList';
import { useAssistantChat } from '../components/assistant/useAssistantChat';
import '../styles/home.css';
import '../styles/assistant.css';

export default function AssistantPage() {
  const { messages, pending, send, retry, clear } = useAssistantChat();
  const inputRef = useRef<ChatInputHandle>(null);

  function pick(question: string) {
    send(question);
    inputRef.current?.focus();
  }

  return (
    <div className="assistant-page">
      <header className="home-heading assistant-header">
        <div>
          <p className="home-eyebrow">Asistente académico</p>
          <h1>Consultá al asistente</h1>
          <p>Preguntale en lenguaje natural y te respondo con contenido real de FIUBA Connect.</p>
        </div>
        {messages.length > 0 && (
          <button type="button" className="assistant-clear" onClick={() => { clear(); inputRef.current?.focus(); }}>
            <HomeIcon name="plus" size={14} />Nueva conversación
          </button>
        )}
      </header>

      <section className="assistant-chat" aria-label="Chat con el asistente">
        <div className="assistant-chat__scroll">
          {messages.length === 0 && !pending
            ? <EmptyState onPick={pick} disabled={pending} />
            : <MessageList messages={messages} pending={pending} onRetry={retry} />}
        </div>
        <ChatInput ref={inputRef} onSend={send} disabled={pending} />
      </section>
      <p className="assistant-disclaimer">
        El asistente solo usa contenido publicado en FIUBA Connect. Verificá siempre las fuentes citadas.
      </p>
    </div>
  );
}
