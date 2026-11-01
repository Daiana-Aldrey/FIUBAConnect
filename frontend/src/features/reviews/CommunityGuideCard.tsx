import { useEffect, useRef } from 'react';
import { useReviewsResource } from './useReviewsResource';
import { periodLabel, type Period } from './types';
import './community-guide.css';

type Content = { title: string; anchor: string; updatedIn?: Period; blocks: { text: string; links: { label: string; url: string }[] }[] };
type Guide = { status: 'available' | 'stale' | 'unavailable'; fetchedAt?: string; sourceUrl: string; matchStatus: string; general?: Content; chair?: Content; chairs?: Content[] };
const sourceFallback = 'https://docs.google.com/document/d/1oeEuieZ5gfdVL36f1WZh88eMt8ICql4JAwYLe9Fxn7M/edit?tab=t.0';
const messages: Record<string, string> = {
  unsupported_plan: 'Esta guía no está vinculada a la carrera y el plan seleccionados.',
  subject_not_found: 'La guía no tiene un apartado identificado para esta materia.',
  ambiguous_subject: 'Hay más de un apartado para el mismo código de materia. Consultá el documento original.',
  chair_not_found: 'No encontramos una correspondencia segura entre esta comisión y los docentes de la guía.',
  ambiguous_chair: 'Hay varios apartados que podrían corresponder a esta comisión. Mostramos solo la información general.',
  general_only: 'La guía contiene información general de esta materia, sin apartados por cátedra.',
};
function safeUrl(value: string): string | undefined {
  try { const url = new URL(value); return ['http:', 'https:'].includes(url.protocol) ? url.href : undefined; } catch { return undefined; }
}
function SourceSection({ content, sourceUrl }: { content: Content; sourceUrl: string }) {
  const updated = content.updatedIn;
  const today = new Date();
  const old = updated && today.getFullYear() * 2 + (today.getMonth() < 6 ? 1 : 2) - (updated.year * 2 + updated.semester) >= 4;
  const anchor = /^[A-Za-z0-9_.-]+$/.test(content.anchor) ? `#heading=${content.anchor}` : '';
  return <details className="community-guide-section">
    <summary><span>{content.title}</span><span className="community-guide-period">{updated ? `Actualizado en ${periodLabel(updated)}` : 'Sin fecha de actualización declarada'}</span></summary>
    <div className="community-guide-content">
      {old && <p className="community-guide-notice">Información antigua: verificá su vigencia antes de organizar tu cursada.</p>}
      {content.blocks.length ? content.blocks.map((block,index) => <div key={index} className="community-guide-block">
        <p>{block.text}</p>
        {block.links.length > 0 && <ul>{block.links.map((link,linkIndex) => safeUrl(link.url) ? <li key={linkIndex}><a href={safeUrl(link.url)} target="_blank" rel="noopener noreferrer">{link.label}</a></li> : null)}</ul>}
      </div>) : <p>Este apartado todavía no tiene información cargada en el documento.</p>}
      <a className="community-guide-source" href={safeUrl(sourceUrl + anchor)} target="_blank" rel="noopener noreferrer">Ver este apartado en el documento ↗</a>
    </div>
  </details>;
}
export default function CommunityGuideCard({ subjectId, sectionId }: { subjectId: string; sectionId?: string }) {
  const query = new URLSearchParams({ subjectId });
  if (sectionId) query.set('sectionId', sectionId);
  const resource = useReviewsResource<Guide>(`/api/reviews/community?${query}`);
  const refresh = useRef(resource.retry);
  refresh.current = resource.retry;
  useEffect(() => {
    const timer = window.setInterval(() => { if (document.visibilityState === 'visible') refresh.current(); }, 5 * 60 * 1000);
    return () => window.clearInterval(timer);
  }, []);
  const guide = resource.data;
  return <section className="reviews-card community-guide" aria-labelledby="community-guide-title">
    <header className="community-guide-header"><div><p className="reviews-eyebrow">Fuente comunitaria externa · No oficial</p><h2 id="community-guide-title">Guía de cursada</h2></div>
      <a href={safeUrl(guide?.sourceUrl ?? sourceFallback)} target="_blank" rel="noopener noreferrer">Abrir documento ↗</a>
    </header>
    <p className="reviews-muted">Información aportada por la comunidad. Puede estar desactualizada y no forma parte de las valoraciones de FIUBA Connect.</p>
    {resource.loading && <p role="status">Consultando la guía comunitaria…</p>}
    {(resource.error || guide?.status === 'unavailable') && <div className="community-guide-notice" role="status"><p>No pudimos consultar la fuente externa. Las reviews de FIUBA Connect siguen disponibles.</p><button type="button" onClick={resource.retry}>Reintentar</button></div>}
    {guide && guide.status !== 'unavailable' && <>
      {guide.status === 'stale' && <p className="community-guide-notice" role="status">No pudimos actualizar la fuente. Se muestra la última consulta disponible.</p>}
      {messages[guide.matchStatus] && <p className="reviews-muted">{messages[guide.matchStatus]}</p>}
      {guide.general && (guide.general.blocks.length > 0 || (!guide.chair && !guide.chairs?.length)) && <SourceSection content={guide.general} sourceUrl={guide.sourceUrl} />}
      {guide.matchStatus === 'subject_overview' && <p className="reviews-muted">Estos son los apartados de la materia en el documento. Pueden incluir cátedras sin oferta actual registrada.</p>}
      {guide.chairs?.map((chair, index) => <SourceSection key={`${chair.anchor}:${index}`} content={chair} sourceUrl={guide.sourceUrl} />)}
      {guide.chair && <SourceSection content={guide.chair} sourceUrl={guide.sourceUrl} />}
    </>}
    {guide?.fetchedAt && <p className="community-guide-fetched">Última consulta a Google: {new Date(guide.fetchedAt).toLocaleString('es-AR')}.</p>}
  </section>;
}
