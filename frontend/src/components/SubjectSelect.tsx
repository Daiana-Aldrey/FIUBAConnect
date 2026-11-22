import { useEffect, useRef, useState, type KeyboardEvent } from 'react';
import { MIN_SEARCH_HINT, isQueryTooShort } from '../utils/search';
import './subject-select.css';

export interface SubjectOption { id: string; name: string; detail?: string }
const normalize = (text: string) => text.normalize('NFD').replace(/[\u0300-\u036f]/g, '').toLowerCase();

export default function SubjectSelect({ id, value, subjects: providedSubjects, onChange, disabled = false, required = false, placeholder = 'Seleccioná una materia' }: {
  id: string; value: string; subjects: SubjectOption[]; onChange: (value: string) => void;
  disabled?: boolean; required?: boolean; placeholder?: string;
}) {
  const trigger = useRef<HTMLButtonElement>(null);
  const search = useRef<HTMLInputElement>(null);
  const root = useRef<HTMLDivElement>(null);
  const menu = useRef<HTMLDivElement>(null);
  const popup = useRef<HTMLDivElement>(null);
  const [open, setOpen] = useState(false);
  const [query, setQuery] = useState('');
  const [active, setActive] = useState(0);
  const selected = providedSubjects.find(subject => subject.id === value);
  const label = (subject: SubjectOption) => subject.detail ? `${subject.name} · ${subject.detail}` : subject.name;
  const searchTooShort = isQueryTooShort(query);
  const words = normalize(query).trim().split(/\s+/).filter(Boolean);
  const matches = searchTooShort
    ? []
    : providedSubjects.filter(subject => words.every(word => normalize(label(subject)).includes(word)));
  const subjects: SubjectOption[] = !required && words.length === 0 ? [{ id: '', name: placeholder }, ...matches] : matches;
  function show(text = '') { setQuery(text); setActive(0); setOpen(true); }
  function close() { setOpen(false); trigger.current?.focus(); }
  function choose(index: number) {
    if (!subjects[index]) return;
    onChange(subjects[index].id); close();
  }
  useEffect(() => {
    if (!open) return;
    search.current?.focus();
    let tabFrame = 0;
    function outside(event: PointerEvent) {
      if (root.current?.contains(event.target as Node)) return;
      // Algunos navegadores atribuyen el pointerdown de la barra nativa al documento.
      const bounds = popup.current?.getBoundingClientRect();
      if (bounds && event.clientX >= bounds.left && event.clientX <= bounds.right
          && event.clientY >= bounds.top && event.clientY <= bounds.bottom) return;
      setOpen(false);
    }
    function keyboard(event: globalThis.KeyboardEvent) {
      if (event.key === 'Escape') {
        event.preventDefault(); event.stopPropagation();
        setOpen(false); trigger.current?.focus();
      } else if (event.key === 'Tab') {
        cancelAnimationFrame(tabFrame);
        // Esperar el movimiento de foco normal antes de decidir si salió del selector.
        tabFrame = requestAnimationFrame(() => {
          if (!root.current?.contains(document.activeElement)) setOpen(false);
        });
      }
    }
    document.addEventListener('pointerdown', outside);
    document.addEventListener('keydown', keyboard);
    return () => {
      document.removeEventListener('pointerdown', outside);
      document.removeEventListener('keydown', keyboard);
      cancelAnimationFrame(tabFrame);
    };
  }, [open]);
  useEffect(() => { if (disabled) setOpen(false); }, [disabled]);
  useEffect(() => {
    if (!open) return;
    const list = menu.current;
    const option = list?.children[active] as HTMLElement | undefined;
    if (!list || !option) return;
    if (option.offsetTop < list.scrollTop) list.scrollTop = option.offsetTop;
    else if (option.offsetTop + option.offsetHeight > list.scrollTop + list.clientHeight)
      list.scrollTop = option.offsetTop + option.offsetHeight - list.clientHeight;
  }, [open, active, query]);
  function searchKeyDown(event: KeyboardEvent<HTMLInputElement>) {
    if (event.nativeEvent.isComposing) return;
    if (event.key === 'Escape') { event.preventDefault(); event.stopPropagation(); close(); }
    else if (event.key === 'ArrowDown' || event.key === 'ArrowUp') {
      event.preventDefault();
      setActive(index => Math.max(0, Math.min(subjects.length - 1, index + (event.key === 'ArrowDown' ? 1 : -1))));
    } else if (event.key === 'Enter') { event.preventDefault(); choose(active); }
  }
  return <div ref={root} className="subject-select">
    <button className="subject-select-trigger" ref={trigger} id={id} type="button" aria-haspopup="dialog" aria-expanded={open} aria-controls={`${id}-popup`}
      disabled={disabled} onKeyDown={event => {
        if (event.key === 'ArrowDown' || event.key === 'ArrowUp') { event.preventDefault(); show(); }
        else if (event.key.length === 1 && event.key !== ' ' && !event.ctrlKey && !event.metaKey && !event.altKey) { event.preventDefault(); show(event.key); }
      }} onClick={() => open ? close() : show()}>
      <span>{selected ? label(selected) : placeholder}</span><span aria-hidden="true">▾</span>
    </button>
    <select className="subject-select-validation" tabIndex={-1} aria-hidden="true" value={value} required={required} disabled={disabled}
      onChange={event => onChange(event.target.value)} onInvalid={event => { event.preventDefault(); show(); }}>
      <option value="">{placeholder}</option>{providedSubjects.map(subject => <option key={subject.id} value={subject.id}>{subject.name}</option>)}
    </select>
    {open && <div ref={popup} id={`${id}-popup`} role="dialog" aria-label="Elegir materia" className="subject-select-popup">
      <div className="subject-select-search">
        <input ref={search} type="search" role="combobox" aria-label="Buscar materia por nombre o código" autoComplete="off"
          aria-autocomplete="list" aria-expanded={open} aria-controls={`${id}-options`}
          aria-activedescendant={subjects[active] ? `${id}-option-${active}` : undefined}
          placeholder="Buscar por nombre o código…" value={query} onKeyDown={searchKeyDown}
          onChange={event => { setQuery(event.target.value); setActive(0); if (menu.current) menu.current.scrollTop = 0; }} />
      </div>
      <div ref={menu} id={`${id}-options`} role="listbox" aria-label="Materias" className="subject-select-options">
        {subjects.map((subject, index) => <div key={subject.id} id={`${id}-option-${index}`} role="option" aria-selected={subject.id === value}
          className={active === index ? 'is-active' : ''} onMouseDown={event => event.preventDefault()} onClick={() => choose(index)}>
          <strong>{subject.name}</strong>{subject.detail && <small>{subject.detail}</small>}
        </div>)}
      </div>
      {subjects.length === 0 && (
        <p className="subject-select-empty" role="status">
          {searchTooShort ? MIN_SEARCH_HINT : 'No encontramos materias con esa búsqueda.'}
        </p>
      )}
    </div>}
  </div>;
}
