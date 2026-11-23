import { useEffect, useId, useRef, useState, type KeyboardEvent } from 'react';
import ForumRichText from './ForumRichText';

interface ForumRichEditorProps {
  id?: string;
  value: string;
  onChange: (next: string) => void;
  placeholder?: string;
  rows?: number;
  maxLength?: number;
  disabled?: boolean;
  autoFocus?: boolean;
  compact?: boolean;
  ariaLabel?: string;
  ariaInvalid?: boolean;
  ariaDescribedBy?: string;
  onKeyDown?: (event: KeyboardEvent<HTMLTextAreaElement>) => void;
}

const MATH_SNIPPETS: { label: string; snippet: string; title: string }[] = [
  { label: 'e²', snippet: '$e^2$', title: 'Potencia / exponente' },
  { label: 'a/b', snippet: '$\\frac{a}{b}$', title: 'Fracción' },
  { label: '∫', snippet: '$\\int_a^b f(x)\\,dx$', title: 'Integral definida' },
  { label: '∑', snippet: '$\\sum_{i=1}^{n} x_i$', title: 'Sumatoria' },
  { label: 'lim', snippet: '$\\lim_{x \\to 0}$', title: 'Límite' },
  { label: 'Matriz', snippet: '$$\n\\begin{pmatrix}\na & b \\\\\nc & d\n\\end{pmatrix}\n$$', title: 'Matriz 2x2' },
];

export default function ForumRichEditor({
  id,
  value,
  onChange,
  placeholder,
  rows = 5,
  maxLength,
  disabled = false,
  autoFocus = false,
  compact = false,
  ariaLabel,
  ariaInvalid,
  ariaDescribedBy,
  onKeyDown,
}: ForumRichEditorProps) {
  const fallbackId = useId();
  const textareaId = id ?? `rich-editor-${fallbackId}`;
  const [mode, setMode] = useState<'write' | 'preview'>('write');
  const [showHelp, setShowHelp] = useState(false);
  const [previewHeight, setPreviewHeight] = useState<number | null>(null);
  const textareaRef = useRef<HTMLTextAreaElement | null>(null);
  const barRef = useRef<HTMLDivElement | null>(null);

  useEffect(() => {
    if (!showHelp) return;
    const onPointerDown = (event: MouseEvent) => {
      if (barRef.current && !barRef.current.contains(event.target as Node)) {
        setShowHelp(false);
      }
    };
    const onKey = (event: globalThis.KeyboardEvent) => {
      if (event.key === 'Escape') setShowHelp(false);
    };
    document.addEventListener('mousedown', onPointerDown);
    document.addEventListener('keydown', onKey);
    return () => {
      document.removeEventListener('mousedown', onPointerDown);
      document.removeEventListener('keydown', onKey);
    };
  }, [showHelp]);

  const switchMode = (next: 'write' | 'preview') => {
    if (next === mode) return;
    if (next === 'preview') {
      if (textareaRef.current) setPreviewHeight(textareaRef.current.offsetHeight);
      setShowHelp(false);
    }
    setMode(next);
  };

  const applyEdit = (before: string, after: string, fallbackInner: string) => {
    if (disabled) return;
    const el = textareaRef.current;
    const start = el ? el.selectionStart : value.length;
    const end = el ? el.selectionEnd : value.length;
    const selected = value.slice(start, end);
    const inner = selected || fallbackInner;
    const inserted = `${before}${inner}${after}`;
    const candidate = value.slice(0, start) + inserted + value.slice(end);
    if (maxLength !== undefined && candidate.length > maxLength) return;

    onChange(candidate);
    setMode('write');

    window.requestAnimationFrame(() => {
      const target = textareaRef.current;
      if (!target) return;
      target.focus();
      const selStart = start + before.length;
      const selEnd = selStart + inner.length;
      target.setSelectionRange(selStart, selEnd);
    });
  };

  const insertBlock = (snippet: string) => {
    if (disabled) return;
    const el = textareaRef.current;
    const start = el ? el.selectionStart : value.length;
    const end = el ? el.selectionEnd : value.length;
    const needsLeadingNewline = start > 0 && value[start - 1] !== '\n' && snippet.includes('\n');
    const prefix = needsLeadingNewline ? '\n' : '';
    const candidate = value.slice(0, start) + prefix + snippet + value.slice(end);
    if (maxLength !== undefined && candidate.length > maxLength) return;

    onChange(candidate);
    setMode('write');

    window.requestAnimationFrame(() => {
      const target = textareaRef.current;
      if (!target) return;
      target.focus();
      const cursor = start + prefix.length + snippet.length;
      target.setSelectionRange(cursor, cursor);
    });
  };

  const handleList = () => {
    const el = textareaRef.current;
    const start = el ? el.selectionStart : value.length;
    const lineStart = value.lastIndexOf('\n', start - 1) + 1;
    const needsNewline = start > lineStart;
    applyEdit(needsNewline ? '\n- ' : '- ', '', 'elemento');
  };

  const handleCode = () => {
    const el = textareaRef.current;
    const start = el ? el.selectionStart : value.length;
    const end = el ? el.selectionEnd : value.length;
    const selected = value.slice(start, end);
    if (selected.includes('\n')) {
      applyEdit('```\n', '\n```', 'código');
    } else {
      applyEdit('`', '`', 'código');
    }
  };

  return (
    <div className={`foros-rich-editor${compact ? ' foros-rich-editor--compact' : ''}`}>
      <div className="foros-rich-editor__bar" ref={barRef}>
        <div className="foros-rich-editor__tabs" role="tablist" aria-label="Modo de edición">
          <button
            type="button"
            role="tab"
            aria-selected={mode === 'write'}
            className={`foros-rich-editor__tab${mode === 'write' ? ' foros-rich-editor__tab--active' : ''}`}
            onClick={() => switchMode('write')}
            disabled={disabled}
          >
            Escribir
          </button>
          <button
            type="button"
            role="tab"
            aria-selected={mode === 'preview'}
            className={`foros-rich-editor__tab${mode === 'preview' ? ' foros-rich-editor__tab--active' : ''}`}
            onClick={() => switchMode('preview')}
            disabled={disabled}
          >
            Vista previa
          </button>
        </div>

        <div
          className={`foros-rich-editor__tools${mode === 'preview' ? ' foros-rich-editor__tools--hidden' : ''}`}
          role="toolbar"
          aria-label={showHelp ? 'Ejemplos rápidos de LaTeX' : 'Formato Markdown y LaTeX'}
          aria-hidden={mode === 'preview' || undefined}
        >
          {showHelp ? (
            MATH_SNIPPETS.map(item => (
              <button
                key={item.label}
                type="button"
                className="foros-rich-editor__tool foros-rich-editor__tool--snippet"
                title={`Insertar: ${item.title}`}
                aria-label={`Insertar ejemplo de ${item.title}`}
                tabIndex={mode === 'preview' ? -1 : undefined}
                disabled={disabled || mode === 'preview'}
                onClick={() => insertBlock(item.snippet)}
              >
                {item.label}
              </button>
            ))
          ) : (
            <>
              <button
                type="button"
                className="foros-rich-editor__tool"
                title="Negrita (**texto**)"
                aria-label="Negrita"
                tabIndex={mode === 'preview' ? -1 : undefined}
                disabled={disabled || mode === 'preview'}
                onClick={() => applyEdit('**', '**', 'texto')}
              >
                <strong>B</strong>
              </button>
              <button
                type="button"
                className="foros-rich-editor__tool"
                title="Itálica (*texto*)"
                aria-label="Itálica"
                tabIndex={mode === 'preview' ? -1 : undefined}
                disabled={disabled || mode === 'preview'}
                onClick={() => applyEdit('*', '*', 'texto')}
              >
                <em style={{ fontFamily: "Georgia, 'Times New Roman', serif", fontSize: '0.95rem' }}>s</em>
              </button>
              <button
                type="button"
                className="foros-rich-editor__tool foros-rich-editor__tool--mono"
                title="Código (`código` o bloque ```)"
                aria-label="Código"
                tabIndex={mode === 'preview' ? -1 : undefined}
                disabled={disabled || mode === 'preview'}
                onClick={handleCode}
              >
                {'</>'}
              </button>
              <button
                type="button"
                className="foros-rich-editor__tool"
                title="Lista (- ítem)"
                aria-label="Lista"
                tabIndex={mode === 'preview' ? -1 : undefined}
                disabled={disabled || mode === 'preview'}
                onClick={handleList}
              >
                • Lista
              </button>
              <span className="foros-rich-editor__sep" aria-hidden="true" />
              <button
                type="button"
                className="foros-rich-editor__tool foros-rich-editor__tool--math"
                title="Fórmula LaTeX en línea ($...$)"
                aria-label="Fórmula LaTeX en línea"
                tabIndex={mode === 'preview' ? -1 : undefined}
                disabled={disabled || mode === 'preview'}
                onClick={() => applyEdit('$', '$', 'e^2')}
              >
                $x$
              </button>
              <button
                type="button"
                className="foros-rich-editor__tool foros-rich-editor__tool--math"
                title="Fórmula LaTeX en bloque ($$...$$)"
                aria-label="Fórmula LaTeX en bloque"
                tabIndex={mode === 'preview' ? -1 : undefined}
                disabled={disabled || mode === 'preview'}
                onClick={() => applyEdit('$$\n', '\n$$', '\\int_0^1 x^2\\,dx')}
              >
                $$x$$
              </button>
            </>
          )}
          <button
            type="button"
            className={`foros-rich-editor__tool foros-rich-editor__tool--help${showHelp ? ' is-open' : ''}`}
            title={showHelp ? 'Volver a herramientas de formato' : 'Ver ejemplos de LaTeX'}
            aria-expanded={showHelp}
            aria-label={showHelp ? 'Cerrar ejemplos de LaTeX' : 'Ver ejemplos de LaTeX'}
            tabIndex={mode === 'preview' ? -1 : undefined}
            disabled={disabled || mode === 'preview'}
            onClick={() => setShowHelp(prev => !prev)}
          >
            ?
          </button>
        </div>
      </div>

      {mode === 'write' ? (
        <textarea
          ref={textareaRef}
          id={textareaId}
          className="foros-textarea foros-rich-editor__textarea"
          rows={rows}
          maxLength={maxLength}
          placeholder={placeholder}
          value={value}
          disabled={disabled}
          autoFocus={autoFocus}
          aria-label={ariaLabel}
          aria-invalid={ariaInvalid}
          aria-describedby={ariaDescribedBy}
          onChange={e => onChange(e.target.value)}
          onKeyDown={onKeyDown}
        />
      ) : (
        <div
          className="foros-rich-editor__preview"
          style={previewHeight ? { height: previewHeight } : undefined}
          aria-live="polite"
        >
          {value.trim() ? (
            <ForumRichText content={value} />
          ) : (
            <p className="foros-rich-editor__empty">Todavía no escribiste nada para previsualizar.</p>
          )}
        </div>
      )}

      <p className="foros-rich-editor__hint">
        Admite <strong>Markdown</strong> y <strong>LaTeX</strong>
      </p>
    </div>
  );
}
