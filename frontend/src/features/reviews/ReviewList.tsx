import RatingStars from './RatingStars';
import { periodLabel, type Review, type ReviewsResult } from './types';
import { Link } from 'react-router-dom';
import RatingButtons from '../../components/forum/RatingButtons';

interface Props {
  result: ReviewsResult;
  busy?: boolean;
  onDelete: (review: Review) => void;
  onEdit: (review: Review) => void;
  sort: string;
  onSort: (sort: 'recent' | 'rating') => void;
  onPage: (page: number) => void;
}
export default function ReviewList({ result, busy = false, sort, onSort, onPage, onEdit, onDelete }: Props) {
  const { summary, reviews, page, size } = result;
  const recentReviews = reviews.filter(review => !review.old);
  const previousReviews = result.oldReviews ?? reviews.filter(review => review.old);
  const recentCount = Math.max(0, summary.count - previousReviews.length);
  const totalPages = Math.ceil(recentCount / size);
  function renderReview(review: Review) {
    return <li key={review.id}>
      <article className={`review-entry${review.old ? ' review-entry--old' : ''}`}>
        <header><span className="review-avatar" aria-hidden="true">{review.author.slice(0, 1).toUpperCase()}</span><div><Link to={`/perfil/${review.authorId}`} className="review-author-link">{review.author}</Link><span className="reviews-period">Cursó en {periodLabel(review.period)}</span></div><RatingStars value={review.rating} /></header>
        {review.old && <p className="review-old-badge">Review antigua · puede no estar vigente</p>}
        {review.comment?.trim() && <p className="review-comment">{review.comment}</p>}
        <RatingButtons contentType="SECTION_REVIEW" contentId={review.id} />
        {review.mine && <div className="review-own-actions"><span>Tu review</span><button type="button" onClick={() => onEdit(review)} aria-label={`Editar tu review de ${periodLabel(review.period)}`}>Editar</button><button type="button" className="review-delete-button" onClick={() => onDelete(review)} aria-label={`Eliminar tu review de ${periodLabel(review.period)}`}>Eliminar</button></div>}
      </article>
    </li>;
  }
  return <section className={`reviews-card reviews-comments${busy ? ' reviews-comments--busy' : ''}`} aria-busy={busy} aria-labelledby="reviews-comments-title">
    <div className="reviews-list-header"><h2 id="reviews-comments-title">Opiniones de estudiantes</h2>
      <div className="reviews-sort" role="group" aria-label="Ordenar opiniones">
        <button type="button" aria-pressed={sort === 'recent'} onClick={() => onSort('recent')}>Más recientes</button>
        <button type="button" aria-pressed={sort === 'rating'} onClick={() => onSort('rating')}>Mejor valoradas</button>
      </div>
    </div>
    <p className="reviews-muted">Experiencias personales de la comunidad. No representan información oficial de la cátedra.</p>
    {recentReviews.length ? <ul className="reviews-list">{recentReviews.map(renderReview)}</ul> : <p className="reviews-empty">{recentCount ? 'No hay opiniones en esta página.' : previousReviews.length ? 'No hay opiniones recientes para esta comisión. Podés consultar las experiencias de cuatrimestres anteriores en el desplegable.' : 'Todavía no hay experiencias publicadas. Cuando estén disponibles, podrás consultarlas acá.'}</p>}
    {totalPages > 1 && <nav className="reviews-pagination" aria-label="Páginas de opiniones">
      <button type="button" disabled={page === 0} onClick={() => onPage(page - 1)}>Anterior</button>
      <span>Página {page + 1} de {totalPages}</span>
      <button type="button" disabled={page + 1 >= totalPages} onClick={() => onPage(page + 1)}>Siguiente</button>
    </nav>}
    {previousReviews.length > 0 && <details className="reviews-old-group">
      <summary>
        <div className="reviews-old-summary-text">
          <span>Reviews anteriores</span>
          <span className="reviews-old-summary-hint">Cursadas de hace {result.oldAfterSemesters} cuatrimestres o más · pueden no estar vigentes</span>
        </div>
        <span className="reviews-old-count">{previousReviews.length} {previousReviews.length === 1 ? 'review' : 'reviews'}</span>
      </summary>
      <div className="reviews-old-content">
        <ul className="reviews-list">{previousReviews.map(renderReview)}</ul>
      </div>
    </details>}
    <p className="reviews-age-note">Las experiencias de {result.oldAfterSemesters} cuatrimestres o más se agrupan como anteriores. Los docentes y la modalidad pueden haber cambiado.</p>
  </section>;
}
