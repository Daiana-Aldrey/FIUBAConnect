import { forwardRef, useEffect, useRef } from 'react';
import { Link } from 'react-router-dom';
import { HomeIcon } from '../Icons';
import MarkdownMessage from './MarkdownMessage';
import { SourceList, SuggestedActions } from './SourceCards';
import type { ChatEntry } from './useAssistantChat';

export const EXAMPLE_QUESTIONS = [
  '¿Hay parciales resueltos de Algoritmos y Programación II?',
  '¿Qué me conviene cursar el próximo cuatrimestre?',
  '¿Cómo busco grupo para el TP?',
  '¿Dónde encuentro apuntes de Sistemas Operativos?',
];

export function EmptyState({ onPick, disabled }: { onPick: (q: string) => void; disabled: boolean }) {
  return (
    <div className="assistant-empty">
      <span className="assistant-empty__mark"><HomeIcon name="sparkle" size={26} /></span>
      <h2>¿En qué te puedo ayudar?</h2>
      <p>
        Respondo con lo que hay en FIUBA Connect: materias, apuntes, consultas de los foros, cátedras,
        eventos y grupos de trabajo. Si algo no está, te lo digo.
      </p>
      <p className="assistant-empty__label">Probá con alguna de estas:</p>
      <ul className="assistant-empty__examples">
        {EXAMPLE_QUESTIONS.map((q) => (
          <li key={q}>
            <button type="button" onClick={() => onPick(q)} disabled={disabled}>{q}</button>
          </li>
        ))}
      </ul>
    </div>
  );
}

function ProfileNotice() {
  return (
    <p className="assistant-notice assistant-notice--profile">
      <HomeIcon name="user" size={15} />
      <span>
        Para recomendaciones más personalizadas, <Link to="/situacion-academica">cargá tu situación académica</Link>.
      </span>
    </p>
  );
}

const AssistantBubble = forwardRef<HTMLDivElement, {
  message: Extract<ChatEntry, { role: 'ASSISTANT' }>; onRetry: () => void; canRetry: boolean;
}>(function AssistantBubble({ message, onRetry, canRetry }, ref) {
  if (message.error) {
    return (
      <div ref={ref} className="assistant-msg assistant-msg--assistant">
        <div className="assistant-bubble assistant-bubble--error" role="alert">
          <p>{message.content}</p>
          {canRetry && <button type="button" className="assistant-retry" onClick={onRetry}>Reintentar</button>}
        </div>
      </div>
    );
  }

  const response = message.response;
  const sources = response?.sources ?? [];
  const actions = response?.suggestedActions ?? [];
  const insufficient = response ? (!response.hasSufficientContext && !response.emptyResultConfirmed) : false;

  return (
    <div ref={ref} className="assistant-msg assistant-msg--assistant">
      <div className={`assistant-bubble${insufficient ? ' assistant-bubble--empty' : ''}`}>
        {insufficient && (
          <div className="assistant-nocontext">
            <strong><HomeIcon name="search" size={16} />No encontré contenido sobre esto en FIUBA Connect</strong>
            <p>
              Probá reformular la pregunta con otras palabras o el nombre de la materia. Y si tenés material
              sobre el tema, podés aportarlo para ayudar a otros estudiantes.
            </p>
          </div>
        )}
        <MarkdownMessage content={message.content} sources={sources} />
        {!insufficient && !response?.appliedAcademicBoost && sources.some((s) => s.badge === 'Materia habilitada') && (
          <p className="assistant-notice assistant-notice--boost">
            <HomeIcon name="book" size={14} />Listé las materias que tenés habilitadas para cursar según tu avance.
          </p>
        )}
        <SourceList sources={sources} />
        <SuggestedActions actions={actions} emphasis={insufficient} />
        {response && !response.academicProfileComplete && <ProfileNotice />}
      </div>
    </div>
  );
});

export function MessageList({ messages, pending, onRetry }: {
  messages: ChatEntry[]; pending: boolean; onRetry: () => void;
}) {
  const endRef = useRef<HTMLDivElement>(null);
  const lastUserRef = useRef<HTMLDivElement>(null);
  const lastAssistantRef = useRef<HTMLDivElement>(null);
  const lastMessage = messages[messages.length - 1];
  const lastMessageId = lastMessage?.id;
  const lastMessageRole = lastMessage?.role;
  let lastUserIndex = -1;
  for (let idx = messages.length - 1; idx >= 0; idx--) {
    if (messages[idx].role === 'USER') {
      lastUserIndex = idx;
      break;
    }
  }

  useEffect(() => {
    if (lastMessageRole === 'ASSISTANT' && !pending) {
      const target = lastUserRef.current ?? lastAssistantRef.current;
      target?.scrollIntoView?.({ behavior: 'smooth', block: 'start' });
      return;
    }
    if (lastMessageRole === 'USER' || pending) {
      endRef.current?.scrollIntoView?.({ behavior: 'smooth', block: 'end' });
    }
  }, [lastMessageId, lastMessageRole, pending]);

  return (
    <>
      <div className="assistant-messages" role="log" aria-live="polite" aria-relevant="additions"
        aria-label="Conversación con el asistente">
        {messages.map((message, i) => message.role === 'USER' ? (
          <div
            key={message.id}
            ref={i === lastUserIndex ? lastUserRef : undefined}
            className="assistant-msg assistant-msg--user"
          >
            <p className="assistant-bubble assistant-bubble--user">
              <span className="assistant-sr">Vos: </span>{message.content}
            </p>
          </div>
        ) : (
          <AssistantBubble
            key={message.id}
            ref={i === messages.length - 1 ? lastAssistantRef : undefined}
            message={message}
            onRetry={onRetry}
            canRetry={i === messages.length - 1 && !pending}
          />
        ))}
        {pending && (
          <div className="assistant-msg assistant-msg--assistant" role="status">
            <div className="assistant-bubble assistant-thinking">
              <span className="assistant-thinking__dots" aria-hidden="true"><i /><i /><i /></span>
              Pensando…
            </div>
          </div>
        )}
      </div>
      <div ref={endRef} aria-hidden="true" />
    </>
  );
}
