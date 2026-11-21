import { Link } from 'react-router-dom';
import { HomeIcon } from '../Icons';
import { formatMaterialKind } from '../../api/library';
import ForumRichText from './ForumRichText';
import RatingButtons from './RatingButtons';
import { formatForumDate, ratingContentType, type PostSummary, type Vote } from './types';

interface PostCardProps {
  post: PostSummary;
  /** Muestra la materia (útil en el feed, que mezcla materias). */
  showSubject?: boolean;
  /** Explicación de por qué se recomienda (feed "Para vos"). */
  reason?: string | null;
  activeTag?: string;
  onTagClick?: (slug: string) => void;
  onRated?: (postId: number, likes: number, dislikes: number, voteByMe: Vote) => void;
}

/**
 * Tarjeta de publicación. El título es el único enlace y se estira sobre toda la tarjeta con un
 * pseudo-elemento: así los botones (votar, tags) no quedan anidados dentro de un <a>.
 */
export default function PostCard({ post, showSubject, reason, activeTag, onTagClick, onRated }: PostCardProps) {
  const isMaterial = post.type === 'MATERIAL';
  const isUnanswered = !isMaterial && post.comments_count === 0;
  const materialLabel = formatMaterialKind(post.material_kind);

  return (
    <article className="foros-post-card">
      <div className="foros-post-card__top">
        <div className="foros-post-card__badges">
          {showSubject && (
            <span className="foros-pill foros-pill--subject">{post.subject.name}</span>
          )}
          {post.professorship && (
            <span className="foros-pill foros-pill--subforum">{post.professorship.name}</span>
          )}
          {isMaterial && (
            <span className="foros-pill foros-pill--material">
              <HomeIcon name="file" size={12} />
              <span>Material{materialLabel ? ` · ${materialLabel}` : ''}</span>
            </span>
          )}
          {isUnanswered && (
            <span className="foros-pill foros-pill--unanswered">
              <span className="foros-pill__dot" aria-hidden="true" />
              <span>Sin responder</span>
            </span>
          )}
          {post.outdated && (
            <span className="foros-pill foros-pill--outdated">Desactualizado</span>
          )}
        </div>

        {reason && (
          <span className="foros-reason">
            <HomeIcon name="sparkle" size={12} />
            <span>{reason}</span>
          </span>
        )}
      </div>

      <h3 className="foros-post-card__title">
        <Link to={`/foros/p/${post.id}`} className="foros-post-card__link">
          {post.title}
        </Link>
      </h3>

      {post.excerpt && (
        <p className="foros-excerpt">
          <ForumRichText content={post.excerpt} compact />
        </p>
      )}

      {(post.tags.length > 0 || post.topic) && (
        <div className="foros-post-tags">
          {post.topic && !post.tags.length && (
            <span className="foros-tag foros-tag--static">#{post.topic.name}</span>
          )}
          {post.tags.map(tag => onTagClick ? (
            <button
              key={tag.slug}
              type="button"
              className={`foros-tag${activeTag === tag.slug ? ' foros-tag--active' : ''}`}
              onClick={() => onTagClick(tag.slug)}
              aria-pressed={activeTag === tag.slug}
            >
              #{tag.name}
            </button>
          ) : (
            <span key={tag.slug} className="foros-tag foros-tag--static">#{tag.name}</span>
          ))}
        </div>
      )}

      <footer className="foros-post-card__footer">
        <div className="foros-meta foros-post-card__meta">
          <Link to={`/perfil/${post.author.id}`} className="foros-author-link foros-post-card__above">
            {post.author.name}
          </Link>
          <span aria-hidden="true">·</span>
          <span>{formatForumDate(post.created_at)}</span>
        </div>

        <div className="foros-card-actions">
          {post.comments_count > 0 && (
            <span className="foros-reply-count" aria-label={`${post.comments_count} ${post.comments_count === 1 ? (isMaterial ? 'comentario' : 'respuesta') : (isMaterial ? 'comentarios' : 'respuestas')}`}>
              <HomeIcon name="message" size={14} />
              <span className="foros-tabular">{post.comments_count}</span>
            </span>
          )}
          <RatingButtons
            contentType={ratingContentType(post.type)}
            contentId={post.id}
            initialSummary={{
              likes: post.likes_count,
              dislikes: post.dislikes_count,
              total: post.likes_count + post.dislikes_count,
              noRatings: post.likes_count + post.dislikes_count === 0,
            }}
            initialVoteByMe={post.vote_by_me}
            onChange={(summary, voteByMe) => onRated?.(post.id, summary.likes, summary.dislikes, voteByMe)}
          />
        </div>
      </footer>
    </article>
  );
}
