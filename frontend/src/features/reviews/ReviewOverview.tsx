import RatingStars from './RatingStars';
import { periodLabel, type ReviewsResult } from './types';

const dayLabels: Record<string, string> = {
  MONDAY: 'Lunes',
  TUESDAY: 'Martes',
  WEDNESDAY: 'Miércoles',
  THURSDAY: 'Jueves',
  FRIDAY: 'Viernes',
  SATURDAY: 'Sábado',
  SUNDAY: 'Domingo',
};

export default function ReviewOverview({ result }: { result: ReviewsResult }) {
  const { section, summary } = result;
  const campus = section.campus === 'PASEO_COLON' ? 'Paseo Colón' : section.campus === 'LAS_HERAS' ? 'Las Heras' : section.campus;
  const dimensions = [
    ['Explicaciones', summary.explanations], ['Exigencia', summary.workload],
    ['Material', summary.material], ['Organización', summary.organization],
  ] as const;
  return <aside className="reviews-overview">
    <section className="reviews-card reviews-official" aria-labelledby="reviews-official-title">
      <span className="reviews-source-badge">Datos de la comisión</span>
      <h2 id="reviews-official-title">Cátedra / comisión {section.code}</h2>
      <p className="reviews-period">Última oferta registrada · {periodLabel(section.period)}</p>
      <dl className="reviews-facts">
        <div><dt>Docentes</dt><dd>{section.professors.length ? section.professors.join(' · ') : 'Sin información registrada'}</dd></div>
        <div><dt>Sede</dt><dd>{campus}</dd></div>
        <div><dt>Horarios</dt><dd>{section.schedules.length ? section.schedules.map((item, index) => <span className="reviews-schedule" key={index}>{dayLabels[item.day] ?? item.day} · {item.start}–{item.end}{item.type ? ` · ${item.type}` : ''}</span>) : 'Sin horarios registrados'}</dd></div>
      </dl>
    </section>
    <section className="reviews-card" aria-labelledby="reviews-summary-title">
      <p className="reviews-eyebrow">Opinión comunitaria</p>
      <h2 id="reviews-summary-title">Valoración de estudiantes</h2>
      {summary.count > 0 && summary.rating != null ? <>
        <div className="reviews-score"><strong>{summary.rating.toLocaleString('es-AR', { minimumFractionDigits: 1, maximumFractionDigits: 1 })}</strong><RatingStars value={summary.rating} /><span>{summary.count} {summary.count === 1 ? 'review' : 'reviews'}</span></div>
        <dl className="reviews-dimensions">{dimensions.map(([label, value]) => <div key={label}><dt>{label}</dt><dd>{value == null ? <span className="reviews-muted">Sin datos</span> : <><meter min={1} max={5} value={value} aria-label={`${label}: ${value.toFixed(1)} de 5`} /><span>{value.toLocaleString('es-AR', { maximumFractionDigits: 1 })}</span></>}</dd></div>)}</dl>
        <p className="reviews-muted">Promedios de las reviews de esta comisión, incluidos períodos anteriores. Exigencia indica el nivel percibido, no la calidad.</p>
      </> : <p className="reviews-empty">Todavía no hay valoraciones para esta cátedra.</p>}
    </section>
  </aside>;
}
