import { useState } from 'react';
import { Link } from 'react-router-dom';
import HomeIcon from '../components/HomeIcon';
import ReviewOverview from '../features/reviews/ReviewOverview';
import ReviewList from '../features/reviews/ReviewList';
import { useReviewsResource } from '../features/reviews/useReviewsResource';
import { type ReviewSubject, type ReviewSection, type ReviewsResult } from '../features/reviews/types';
import '../styles/connections.css';
import '../styles/reviews.css';

function professorSurname(professors: string[]): string {
  const roles = [
    /\(\s*profesor(?:\/a|a)?\s+adjunto(?:\/a|a)?\s*\)/i,
    /\(\s*profesor(?:\/a|a)?\s+asociado(?:\/a|a)?\s*\)/i,
    /\(\s*profesor(?:\/a|a)?\s+titular(?:\/a)?\s*\)/i,
  ];
  for (const role of roles) {
    const professor = professors.find(name => role.test(name));
    if (professor) return professor.trim().split(/\s+/)[0];
  }
  return '';
}

export default function ReviewsPage() {
  const [subjectId, setSubjectId] = useState('');
  const [sectionId, setSectionId] = useState('');
  const [sort, setSort] = useState<'recent' | 'rating'>('recent');
  const [page, setPage] = useState(0);
  const subjects = useReviewsResource<ReviewSubject[]>('/api/reviews/subjects');
  const sections = useReviewsResource<ReviewSection[]>(subjectId ? `/api/reviews/subjects/${encodeURIComponent(subjectId)}/sections` : null);
  const query = new URLSearchParams({ subjectId, sectionId, sort, page: String(page) });
  const result = useReviewsResource<ReviewsResult>(subjectId && sectionId ? `/api/reviews?${query}` : null);
  const error = subjects.error || sections.error || result.error;
  const loading = subjects.loading || sections.loading || result.loading;
  function retry() {
    if (subjects.error) subjects.retry();
    else if (sections.error) sections.retry();
    else result.retry();
  }
  return <div className="reviews-page">
    <Link className="connections-back" to="/vida-universitaria"><HomeIcon name="chevron-left" size={16} />Vida universitaria</Link>
    <header className="reviews-heading"><p className="reviews-eyebrow">Comunidad FIUBA</p><h1>Reviews de cátedras</h1><p>Experiencias de estudiantes para elegir tu próxima cursada.</p></header>
    <div className="reviews-filters">
      <div className="reviews-subject"><label htmlFor="reviews-subject">Materia</label>
        <select id="reviews-subject" value={subjectId} disabled={subjects.loading || !subjects.data?.length} onChange={event => {
          setSubjectId(event.target.value); setSectionId(''); setPage(0); setSort('recent');
        }}>
          <option value="">Seleccioná una materia</option>
          {subjects.data?.map(subject => <option key={subject.id} value={subject.id}>{subject.name} · {subject.code} · {subject.career} · {subject.plan}</option>)}
        </select>
      </div>
      {sections.data && sections.data.length > 0 && <div className="reviews-section-options" role="group" aria-label="Cátedra o comisión">
        <span>Cátedra / comisión</span>
        <div>{sections.data.map(section => <button type="button" key={section.id} aria-pressed={sectionId === String(section.id)} onClick={() => { setSectionId(String(section.id)); setPage(0); }}>Comisión {section.code}{professorSurname(section.professors) ? ` ${professorSurname(section.professors)}` : ''}</button>)}</div>
      </div>}
    </div>
    {error && <div className="reviews-error" role="alert"><p>{error}</p><button type="button" onClick={retry}>Reintentar</button></div>}
    {loading && <p className="reviews-loading" role="status">Cargando {subjects.loading ? 'materias' : sections.loading ? 'cátedras' : 'reviews'}…</p>}
    {!loading && !error && !result.data && <div className="reviews-card reviews-welcome">
      <span className="reviews-welcome-icon"><HomeIcon name="message" size={26} /></span>
      <h2>{!subjects.data?.length ? 'Todavía no hay oferta académica disponible' : subjectId && !sections.data?.length ? 'Esta materia no tiene comisiones registradas' : sectionId ? 'Sin información disponible' : 'Elegí la cursada que querés conocer'}</h2>
      <p>{!subjects.data?.length ? 'Las materias aparecerán cuando se cargue su oferta en el sistema.' : 'Seleccioná una materia y una cátedra para consultar sus valoraciones y comentarios.'}</p>
    </div>}
    {result.data && !error && <div className="reviews-layout">
      <ReviewOverview result={result.data} />
      <ReviewList result={result.data} sort={sort} onSort={value => { setSort(value); setPage(0); }} onPage={setPage} />
    </div>}
  </div>;
}
