// src/components/forum/ForumTopicTags.tsx
import { useEffect, useState } from 'react';
import { http } from '../../api/http';

type TagOption = { id: number; slug: string; display_name: string; usage_count: number };

interface Props {
  subjectCode: string;
  /** slug del tag activo; '' = sin filtro. */
  value: string;
  onChange: (slug: string) => void;
  limit?: number;
}

/** #Tags más usados de la materia como filtro horizontal; "Todos" quita el filtro. */
export default function ForumTopicTags({ subjectCode, value, onChange, limit = 12 }: Props) {
  const [tags, setTags] = useState<TagOption[]>([]);

  useEffect(() => {
    if (!subjectCode) return;
    let cancelled = false;
    http.get<TagOption[]>(`/api/forums/tags?subject_code=${encodeURIComponent(subjectCode)}&limit=${limit}`)
      .then(list => {
        if (!cancelled) setTags(list);
      })
      .catch(() => undefined);
    return () => {
      cancelled = true;
    };
  }, [subjectCode, limit]);

  // Si el tag activo vino de una tarjeta y no está entre los populares, se muestra igual.
  const options = value && !tags.some(t => t.slug === value)
    ? [{ id: -1, slug: value, display_name: value, usage_count: 0 }, ...tags]
    : tags;

  if (options.length === 0) return null;

  return (
    <div className="foros-tags" role="group" aria-label="Filtrar por etiqueta">
      <button
        type="button"
        className={`foros-tag${value === '' ? ' foros-tag--active' : ''}`}
        aria-pressed={value === ''}
        onClick={() => onChange('')}
      >
        Todos
      </button>
      {options.map(t => (
        <button
          key={t.slug}
          type="button"
          className={`foros-tag${value === t.slug ? ' foros-tag--active' : ''}`}
          aria-pressed={value === t.slug}
          onClick={() => onChange(value === t.slug ? '' : t.slug)}
        >
          #{t.display_name}
        </button>
      ))}
    </div>
  );
}
