import { useEffect, useState } from 'react';
import { Link } from 'react-router-dom';
import HomeIcon from '../HomeIcon';

type Author = { id: number; name: string; avatar_url?: string | null };

interface SuggestedPost {
  id: number;
  type: 'QUESTION' | 'MATERIAL';
  title: string;
  professorship: { id: number; name: string } | null;
  material_kind: string | null;
  comments_count: number;
  likes_count: number;
  dislikes_count: number;
}

interface SuggestedAnswer {
  id: number;
  excerpt: string;
  author: Author;
  likes_count: number;
  post: { id: number; title: string };
}

interface Suggestions {
  questions: SuggestedPost[];
  answers: SuggestedAnswer[];
  materials: SuggestedPost[];
}

interface Props {
  postId: number;
  professorshipId: number | null;
}

export default function RelatedSuggestions({ postId, professorshipId }: Props) {
  const [suggestions, setSuggestions] = useState<Suggestions | null>(null);

  useEffect(() => {
    let cancelled = false;
    setSuggestions(null);
    fetch(`/api/forums/posts/${postId}/suggestions`, { credentials: 'include' })
      .then(res => (res.ok ? res.json() : null))
      .then((data: Suggestions | null) => {
        if (!cancelled) setSuggestions(data);
      })
      .catch(() => undefined);
    return () => {
      cancelled = true;
    };
  }, [postId]);

  if (
    !suggestions ||
    suggestions.questions.length + suggestions.answers.length + suggestions.materials.length === 0
  ) {
    return null;
  }

  const professorshipLabel = (p: SuggestedPost) =>
    p.professorship
      ? p.professorship.id === professorshipId
        ? 'Tu cátedra'
        : p.professorship.name
      : 'General de la materia';

  return (
    <aside className="home-panel foros-related" aria-labelledby="related-heading">
      <header className="home-panel__header">
        <div>
          <p className="home-eyebrow">Te puede servir</p>
          <h2 id="related-heading">Contenido relacionado</h2>
        </div>
      </header>

      {suggestions.questions.length > 0 && (
        <div className="foros-related__group">
          <h3 className="foros-related__title">Consultas similares</h3>
          {suggestions.questions.map(q => (
            <Link key={q.id} to={`/foros/p/${q.id}`} className="home-academic-card">
              <span className="home-icon-tile home-icon-tile--blue">
                <HomeIcon name="message" size={16} />
              </span>
              <span className="home-academic-card__text">
                <strong>{q.title}</strong>
                <span className="foros-meta">
                  <span>{professorshipLabel(q)}</span>
                  <span>·</span>
                  <span>
                    {q.comments_count} {q.comments_count === 1 ? 'respuesta' : 'respuestas'}
                  </span>
                </span>
              </span>
            </Link>
          ))}
        </div>
      )}

      {suggestions.answers.length > 0 && (
        <div className="foros-related__group">
          <h3 className="foros-related__title">Respuestas destacadas</h3>
          {suggestions.answers.map(a => (
            <Link key={a.id} to={`/foros/p/${a.post.id}`} className="home-academic-card">
              <span className="home-icon-tile home-icon-tile--warm">
                <HomeIcon name="sparkle" size={16} />
              </span>
              <span className="home-academic-card__text">
                <span className="foros-related__quote">{a.excerpt}</span>
                <span className="foros-meta">
                  <Link to={`/perfil/${a.author.id}`} className="foros-author-link" onClick={event => event.stopPropagation()}>{a.author.name}</Link>
                  <span>·</span>
                  <span>
                    {a.likes_count} {a.likes_count === 1 ? 'like' : 'likes'}
                  </span>
                  <span>·</span>
                  <span>en “{a.post.title}”</span>
                </span>
              </span>
            </Link>
          ))}
        </div>
      )}

      {suggestions.materials.length > 0 && (
        <div className="foros-related__group">
          <h3 className="foros-related__title">Materiales</h3>
          {suggestions.materials.map(m => (
            <Link key={m.id} to={`/foros/p/${m.id}`} className="home-academic-card">
              <span className="home-icon-tile home-icon-tile--green">
                <HomeIcon name="bookmark" size={16} />
              </span>
              <span className="home-academic-card__text">
                <strong>{m.title}</strong>
                <span className="foros-meta">
                  {m.material_kind && (
                    <span className="foros-badge foros-badge--material">{m.material_kind}</span>
                  )}
                  <span>{professorshipLabel(m)}</span>
                </span>
              </span>
            </Link>
          ))}
        </div>
      )}
    </aside>
  );
}
