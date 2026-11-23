import { useEffect, useRef, useState } from 'react';
import { HomeIcon, type HomeIconName } from '../Icons';

type Item = { label: string; icon: HomeIconName; onSelect: () => void; danger?: boolean };

export default function CommentMenu({ mine, onViewThread, onShare, onCopyText, onReport, onEdit, onDelete }: {
  mine: boolean;
  onViewThread: () => void;
  onShare: () => void;
  onCopyText: () => void;
  onReport: () => void;
  onEdit: () => void;
  onDelete: () => void;
}) {
  const [open, setOpen] = useState(false);
  const root = useRef<HTMLDivElement>(null);
  const trigger = useRef<HTMLButtonElement>(null);
  const list = useRef<HTMLDivElement>(null);

  const items: Item[] = [
    { label: 'Ver hilo', icon: 'message', onSelect: onViewThread },
    { label: 'Compartir comentario', icon: 'share', onSelect: onShare },
    { label: 'Copiar texto', icon: 'copy', onSelect: onCopyText },
    ...(mine
      ? [
          { label: 'Editar', icon: 'edit', onSelect: onEdit },
          { label: 'Eliminar', icon: 'trash', onSelect: onDelete, danger: true },
        ] satisfies Item[]
      : [{ label: 'Reportar', icon: 'flag', onSelect: onReport }] satisfies Item[]),
  ];

  useEffect(() => {
    if (!open) return;
    list.current?.querySelector<HTMLButtonElement>('button')?.focus();
    function outside(event: PointerEvent) {
      if (!root.current?.contains(event.target as Node)) setOpen(false);
    }
    document.addEventListener('pointerdown', outside);
    return () => document.removeEventListener('pointerdown', outside);
  }, [open]);

  function close() {
    setOpen(false);
    trigger.current?.focus();
  }

  function onKeyDown(event: React.KeyboardEvent) {
    if (event.key === 'Escape') { event.preventDefault(); close(); return; }
    if (event.key !== 'ArrowDown' && event.key !== 'ArrowUp') return;
    event.preventDefault();
    const buttons = Array.from(list.current?.querySelectorAll<HTMLButtonElement>('button') ?? []);
    const index = buttons.indexOf(document.activeElement as HTMLButtonElement);
    const next = event.key === 'ArrowDown' ? (index + 1) % buttons.length : (index - 1 + buttons.length) % buttons.length;
    buttons[next]?.focus();
  }

  return (
    <div className="foros-comment-menu" ref={root} onKeyDown={onKeyDown}>
      <button ref={trigger} type="button" className="foros-comment-menu__trigger" aria-label="Más acciones"
        aria-haspopup="menu" aria-expanded={open} onClick={() => setOpen(!open)}>
        <svg width="18" height="18" viewBox="0 0 24 24" fill="currentColor" aria-hidden="true">
          <circle cx="12" cy="5" r="1.8" /><circle cx="12" cy="12" r="1.8" /><circle cx="12" cy="19" r="1.8" />
        </svg>
      </button>
      {open && (
        <div ref={list} className="foros-comment-menu__list" role="menu">
          {items.map(item => (
            <button key={item.label} type="button" role="menuitem"
              className={`foros-comment-menu__item${item.danger ? ' foros-comment-menu__item--danger' : ''}`}
              onClick={() => { setOpen(false); item.onSelect(); }}>
              <HomeIcon name={item.icon} size={16} />
              {item.label}
            </button>
          ))}
        </div>
      )}
    </div>
  );
}
