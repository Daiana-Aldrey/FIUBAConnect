// src/components/forum/ForumTopicTags.tsx
import { useEffect, useState } from 'react';

type Topic = { id: number; name: string };

interface Props {
  subjectCode: string;
  value: string;
  onChange: (topicId: string) => void;
}

/** Temas de la materia como tags seleccionables; "Todos" quita el filtro. */
export default function ForumTopicTags({ subjectCode, value, onChange }: Props) {
  const [topics, setTopics] = useState<Topic[]>([]);

  useEffect(() => {
    let cancelled = false;
    fetch(`/api/forums/subjects/${encodeURIComponent(subjectCode)}/topics`, { credentials: 'include' })
      .then(res => (res.ok ? (res.json() as Promise<Topic[]>) : []))
      .then(list => {
        if (!cancelled) setTopics(list);
      })
      .catch(() => undefined);
    return () => {
      cancelled = true;
    };
  }, [subjectCode]);

  const tags = [{ id: '', name: 'Todos' }, ...topics.map(t => ({ id: String(t.id), name: t.name }))];

  return (
    <div className="foros-tags" role="group" aria-label="Filtrar por tema">
      {tags.map(t => (
        <button
          key={t.id || 'all'}
          type="button"
          className={`foros-tag${value === t.id ? ' foros-tag--active' : ''}`}
          aria-pressed={value === t.id}
          onClick={() => onChange(t.id)}
        >
          {t.id ? `#${t.name}` : t.name}
        </button>
      ))}
    </div>
  );
}
