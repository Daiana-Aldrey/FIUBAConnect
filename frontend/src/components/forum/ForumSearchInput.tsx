// src/components/forum/ForumSearchInput.tsx
import { useEffect, useState } from 'react';
import { SearchIcon } from '../Icons';

const DEBOUNCE_MS = 350;

interface Props {
  value: string;
  onSearch: (query: string) => void;
  placeholder: string;
}

/** Buscador con espera mientras se escribe; Enter busca de inmediato. */
export default function ForumSearchInput({ value, onSearch, placeholder }: Props) {
  const [draft, setDraft] = useState(value);

  useEffect(() => setDraft(value), [value]);

  useEffect(() => {
    if (draft.trim() === value) return;
    const timer = setTimeout(() => onSearch(draft.trim()), DEBOUNCE_MS);
    return () => clearTimeout(timer);
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [draft]);

  return (
    <form
      className="foros-search"
      role="search"
      onSubmit={e => {
        e.preventDefault();
        if (draft.trim() !== value) onSearch(draft.trim());
      }}
    >
      <span className="foros-search__icon">
        <SearchIcon />
      </span>
      <input
        className="foros-search__input"
        type="search"
        aria-label={placeholder}
        placeholder={placeholder}
        value={draft}
        onChange={e => setDraft(e.target.value)}
      />
    </form>
  );
}
