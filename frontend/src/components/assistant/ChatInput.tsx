import { forwardRef, useEffect, useImperativeHandle, useRef, useState, type FormEvent, type KeyboardEvent } from 'react';
import { HomeIcon } from '../Icons';
import { MAX_QUERY_LENGTH } from '../../types/assistant';

export interface ChatInputHandle { focus: () => void }

interface Props {
  onSend: (text: string) => boolean;
  disabled: boolean;
}

const MAX_TEXTAREA_HEIGHT = 104;

const ChatInput = forwardRef<ChatInputHandle, Props>(function ChatInput({ onSend, disabled }, ref) {
  const [value, setValue] = useState('');
  const inputRef = useRef<HTMLTextAreaElement>(null);
  useImperativeHandle(ref, () => ({ focus: () => inputRef.current?.focus() }));

  useEffect(() => {
    const el = inputRef.current;
    if (!el) return;
    el.style.height = 'auto';
    const nextHeight = Math.min(el.scrollHeight, MAX_TEXTAREA_HEIGHT);
    el.style.height = `${nextHeight}px`;
    el.style.overflowY = el.scrollHeight > MAX_TEXTAREA_HEIGHT ? 'auto' : 'hidden';
  }, [value]);

  const remaining = MAX_QUERY_LENGTH - value.length;
  const canSend = !disabled && value.trim().length > 0;

  function submit(event?: FormEvent) {
    event?.preventDefault();
    if (!canSend) return;
    if (onSend(value)) {
      setValue('');
      inputRef.current?.focus();
    }
  }

  function onKeyDown(event: KeyboardEvent<HTMLTextAreaElement>) {
    // Enter envía; Shift+Enter inserta un salto de línea.
    if (event.key === 'Enter' && !event.shiftKey && !event.nativeEvent.isComposing) {
      event.preventDefault();
      submit();
    }
  }

  return (
    <form className="assistant-form" onSubmit={submit}>
      <label htmlFor="assistant-input" className="assistant-sr">Tu pregunta para el asistente</label>
      <textarea
        id="assistant-input"
        ref={inputRef}
        className="assistant-form__input"
        rows={1}
        maxLength={MAX_QUERY_LENGTH}
        value={value}
        placeholder="Preguntame sobre materias, apuntes, foros o grupos…"
        aria-describedby="assistant-counter assistant-hint"
        onChange={(e) => setValue(e.target.value)}
        onKeyDown={onKeyDown}
      />
      <div className="assistant-form__footer">
        <span id="assistant-hint" className="assistant-form__hint">Enter para enviar · Shift+Enter salto</span>
        <span id="assistant-counter" className={`assistant-form__counter${remaining <= 50 ? ' assistant-form__counter--low' : ''}`}>
          {value.length}/{MAX_QUERY_LENGTH}
        </span>
        <button type="submit" className="assistant-form__send" disabled={!canSend}>
          Enviar<HomeIcon name="arrow-right" size={14} />
        </button>
      </div>
    </form>
  );
});

export default ChatInput;
