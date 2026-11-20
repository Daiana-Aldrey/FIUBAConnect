import PageHeading from '../components/PageHeading';
import PublishAction from '../components/PublishAction';
import CommunityGuideCard from '../features/reviews/CommunityGuideCard';
import SubjectSelect from '../components/SubjectSelect';
import { useEffect, useRef, useState } from 'react';
import { Link, useSearchParams } from 'react-router-dom';
import { HomeIcon } from '../components/Icons';
import { findMatchingSubject } from '../utils/subjectQueryMatch';
import ReviewOverview from '../features/reviews/ReviewOverview';
import DeleteReviewDialog from '../features/reviews/DeleteReviewDialog';
import EditReviewForm from '../features/reviews/EditReviewForm';
import ReviewForm from '../features/reviews/ReviewForm';
import ReviewList from '../features/reviews/ReviewList';
import SectionCarousel from '../features/reviews/SectionCarousel';
import { useReviewsResource } from '../features/reviews/useReviewsResource';
import { type Review, type ReviewSubject, type ReviewSection, type ReviewsResult } from '../features/reviews/types';
import '../styles/connections.css';
import '../styles/reviews.css';

export default function ReviewsPage() {
  const [deleting, setDeleting] = useState<Review | null>(null);
  const [deleted, setDeleted] = useState(false);
  const [editing, setEditing] = useState<Review | null>(null);
  const [editSaved, setEditSaved] = useState(false);
  const [composing, setComposing] = useState(false);
  const [published, setPublished] = useState(false);
  const [searchParams] = useSearchParams();
  const searchKey = searchParams.toString();
  const appliedSubjectKeyRef = useRef<string | null>(null);
  const appliedSectionKeyRef = useRef<string | null>(null);
  const [subjectId, setSubjectId] = useState('');
  const [sectionId, setSectionId] = useState('');
  const [sort, setSort] = useState<'recent' | 'rating'>('recent');
  const [page, setPage] = useState(0);
  const subjects = useReviewsResource<ReviewSubject[]>('/api/reviews/subjects');
  const sections = useReviewsResource<ReviewSection[]>(subjectId ? `/api/reviews/subjects/${encodeURIComponent(subjectId)}/sections` : null);

  useEffect(() => {
    if (!subjects.data?.length || appliedSubjectKeyRef.current === searchKey) return;
    const match = findMatchingSubject(subjects.data, searchParams);
    appliedSubjectKeyRef.current = searchKey;
    if (match) {
      setSubjectId(String(match.id));
      setSectionId('');
      setPage(0);
      setSort('recent');
    }
  }, [subjects.data, searchKey, searchParams]);

  useEffect(() => {
    if (!subjectId || !sections.data?.length) return;
    const qSectionId = searchParams.get('sectionId')?.trim();
    const sectionKey = `${searchKey}:${subjectId}`;
    if (qSectionId && appliedSectionKeyRef.current !== sectionKey) {
      const match = sections.data.find((section) => String(section.id) === qSectionId);
      appliedSectionKeyRef.current = sectionKey;
      if (match) {
        setSectionId(String(match.id));
        setPage(0);
        return;
      }
    }
    if (!sectionId || !sections.data.some((section) => String(section.id) === sectionId)) {
      setSectionId(String(sections.data[0].id));
      setPage(0);
    }
  }, [sections.data, subjectId, sectionId, searchKey, searchParams]);
  const query = new URLSearchParams({ subjectId, sectionId, sort, page: String(page) });
  const result = useReviewsResource<ReviewsResult>(
    subjectId && sectionId ? `/api/reviews?${query}` : null,
    { keepPreviousData: true },
  );
  const error = subjects.error || sections.error || result.error;
  const showLoading = subjects.loading || sections.loading || (result.loading && !result.data);
  function retry() {
    if (subjects.error) subjects.retry();
    else if (sections.error) sections.retry();
    else result.retry();
  }
  return <div className="reviews-page">
    <Link className="connections-back" to="/vida-universitaria"><HomeIcon name="chevron-left" size={16} />Vida universitaria</Link>
    <header className="reviews-heading reviews-heading--actions"><div><PageHeading eyebrow="Comunidad FIUBA" title="Reviews de cátedras" description="Experiencias de estudiantes para elegir tu próxima cursada." /></div>
      <PublishAction onClick={() => { setPublished(false); setDeleted(false); setEditSaved(false); setComposing(true); }}>Agregar una review</PublishAction>
    </header>
    <div className="reviews-filters">
      <div className="reviews-subject"><label htmlFor="reviews-subject">Materia</label>
        <SubjectSelect id="reviews-subject" value={subjectId} subjects={(subjects.data ?? []).map(subject => ({ id: String(subject.id), name: subject.name, detail: `${subject.code} · ${subject.career} · ${subject.plan}` }))}
          disabled={composing || subjects.loading || !subjects.data?.length} onChange={value => {
            setPublished(false); setDeleted(false); setEditSaved(false); setSubjectId(value); setSectionId(''); setPage(0); setSort('recent');
          }} />
      </div>
      {subjectId && sections.data && sections.data.length > 0 && (
        <SectionCarousel
          sections={sections.data}
          selectedId={sectionId}
          disabled={composing}
          onSelect={value => {
            setPublished(false);
            setDeleted(false);
            setEditSaved(false);
            setSectionId(value);
            setPage(0);
          }}
        />
      )}
    </div>
    {deleted && <p role="status">Tu review se eliminó. Podés volver a publicar una experiencia para esa cursada.</p>}
    {editSaved && <p role="status">Los cambios de tu review se guardaron.</p>}
    {published && <p role="status">Tu review se publicó. Ya forma parte de las valoraciones de la comisión.</p>}
    {composing && <ReviewForm initialSubjectId={subjectId} initialSectionId={sectionId} onCancel={() => setComposing(false)} onPublished={(subject, section) => {
      setSubjectId(subject); setSectionId(section); setComposing(false); setPublished(true); setPage(0); setSort('recent'); sections.retry(); result.retry();
    }} />}
    {editing && <EditReviewForm key={editing.id} review={editing}
      subjectName={subjects.data?.find(subject => String(subject.id) === subjectId)?.name ?? 'Materia seleccionada'}
      sectionCode={sections.data?.find(section => String(section.id) === sectionId)?.code ?? result.data?.section.code ?? ''}
      onCancel={() => setEditing(null)} onSaved={() => { setEditing(null); setEditSaved(true); sections.retry(); result.retry(); }} />}
    {deleting && <DeleteReviewDialog review={deleting}
      subjectName={subjects.data?.find(subject => String(subject.id) === subjectId)?.name ?? 'Materia seleccionada'}
      sectionCode={sections.data?.find(section => String(section.id) === sectionId)?.code ?? result.data?.section.code ?? ''}
      onCancel={() => setDeleting(null)} onDeleted={() => {
        setDeleting(null); setDeleted(true); setPage(0); sections.retry(); result.retry();
      }} />}
    {error && <div className="reviews-error" role="alert"><p>{error}</p><button type="button" onClick={retry}>Reintentar</button></div>}
    {showLoading && <p className="reviews-loading" role="status">Cargando {subjects.loading ? 'materias' : sections.loading ? 'cátedras' : 'reviews'}…</p>}
    {subjectId && <CommunityGuideCard key={subjectId} subjectId={subjectId} sectionId={sectionId || undefined} />}
    {!showLoading && !error && !result.data && (!subjectId || sections.data?.length === 0) && <div className="reviews-card reviews-welcome">
      <span className="reviews-welcome-icon"><HomeIcon name="message" size={26} /></span>
      <h2>{!subjects.data?.length ? 'Todavía no hay oferta académica disponible' : subjectId && !sections.data?.length ? 'Esta materia no tiene comisiones registradas' : sectionId ? 'Sin información disponible' : 'Elegí la cursada que querés conocer'}</h2>
      <p>{!subjects.data?.length ? 'Las materias aparecerán cuando se cargue su oferta en el sistema.' : 'Seleccioná una materia y una cátedra para consultar sus valoraciones y comentarios.'}</p>
    </div>}
    {subjectId && !sectionId && !showLoading && !error && <p className="reviews-muted">Seleccioná una comisión para consultar las valoraciones y reviews de FIUBA Connect.</p>}
    {result.data && !error && <div className={`reviews-layout${result.loading ? ' reviews-layout--busy' : ''}`}>
      <ReviewList result={result.data} busy={result.loading} sort={sort} onSort={value => { setSort(value); setPage(0); }} onPage={setPage} onEdit={review => { setPublished(false); setDeleted(false); setEditSaved(false); setEditing(review); }} onDelete={review => { setPublished(false); setEditSaved(false); setDeleted(false); setDeleting(review); }} />
      <ReviewOverview result={result.data} />
    </div>}
  </div>;
}
