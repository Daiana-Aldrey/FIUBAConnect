import { Link } from 'react-router-dom';
import { HomeIcon } from '../Icons';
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
  return (
    <article className="home-academic-card foros-post-card">
      <span className={`home-icon-tile home-icon-tile--${isMaterial ? 'green' : 'blue'}`}>
        <HomeIcon name={isMaterial ? 'bookmark' : 'message'} />
      </span>

      <span className="home-academic-card__text">
        {reason && (
          <span className="foros-reason">
            <HomeIcon name="sparkle" size={12} /> {reason}
          </span>
        )}
        <span className="foros-meta" style={{ marginTop: 0, marginBottom: 4 }}>
          {showSubject && <span className="foros-badge foros-badge--topic">{post.subject.name}</span>}
          {isMaterial && (
            <span className="foros-badge foros-badge--material">
              Material{post.material_kind ? ` · ${post.material_kind}` : ''}
            </span>
          )}
          {post.professorship && <span className="foros-badge foros-badge--topic">{post.professorship.name}</span>}
          {post.outdated && <span className="foros-badge">Desactualizado</span>}
        </span>

        <Link to={`/foros/p/${post.id}`} className="foros-post-card__link">
          <strong>{post.title}</strong>
        </Link>
        {post.excerpt && <span className="foros-excerpt">{post.excerpt}</span>}

        {(post.tags.length > 0 || post.topic) && (
          <span className="foros-post-tags">
            {post.topic && !post.tags.length && <span className="foros-tag foros-tag--static">#{post.topic.name}</span>}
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
          </span>
        )}

        <span className="foros-meta">
          <Link to={`/perfil/${post.author.id}`} className="foros-author-link foros-post-card__above">{post.author.name}</Link>
          <span>·</span>
          <span>{formatForumDate(post.created_at)}</span>
          <span>·</span>
          <span>{post.comments_count} {post.comments_count === 1 ? 'comentario' : 'comentarios'}</span>
        </span>
      </span>

      <span className="foros-card-actions">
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
        <HomeIcon name="chevron" size={14} />
      </span>
    </article>
  );
}
