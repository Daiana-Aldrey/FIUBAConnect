import { Link } from 'react-router-dom';
import { HomeIcon } from '../Icons';
import './activity-item.css';

interface ActivityItemDto {
  id: number;
  actionType: string;
  targetType: string;
  targetId: number;
  subjectCode: string | null;
  metadata: Record<string, any>;
  createdAt: string;
}

function shorten(text: string, limit: number): string {
  const characters = Array.from(text);
  return characters.length > limit ? characters.slice(0, limit - 1).join('').trimEnd() + '…' : text;
}

export default function ActivityItem({ item, compact = false }: { item: ActivityItemDto; compact?: boolean }) {
  const {
    actionType,
    targetId,
    subjectCode,
    metadata,
    createdAt
  } = item;

  const title = metadata?.target_title || metadata?.title || 'Publicación';
  const author = metadata?.target_author || metadata?.author || 'Tú';
  const visibleTitle = compact ? shorten(String(title), 140) : title;
  const visibleAuthor = compact ? shorten(String(author), 40) : author;
  const date = new Date(createdAt).toLocaleDateString('es-AR', {
    day: 'numeric',
    month: 'short',
    hour: '2-digit',
    minute: '2-digit'
  });

  const postId = metadata?.post_id ?? targetId;
  const linkTo = `/foros/p/${postId}`;

  const iconByType: Record<string, string> = {
    POST_CREATED: 'message',
    COMMENT_CREATED: 'message',
    POST_RATED: 'message',
    CONNECTION_REQUEST_SENT: 'people',
    CONNECTION_ACCEPTED: 'people',
    CONNECTION_REJECTED: 'people',
    MATCH_FOUND: 'people',
    REVIEW_PUBLISHED: 'book',
    AGENDA_EVENT_CREATED: 'calendar',
    FILE_UPLOADED: 'file',
    DEFAULT: 'message'
  };

  const labelByType: Record<string, string> = {
    POST_CREATED: 'Publicaste',
    COMMENT_CREATED: 'Comentaste',
    POST_RATED: 'Valoraste',
    CONNECTION_REQUEST_SENT: 'Solicitaste conexión',
    CONNECTION_ACCEPTED: 'Conexión aceptada',
    CONNECTION_REJECTED: 'Solicitud rechazada',
    MATCH_FOUND: 'Nuevo match',
    REVIEW_PUBLISHED: 'Publicaste review',
    AGENDA_EVENT_CREATED: 'Evento de agenda',
    FILE_UPLOADED: 'Archivo subido',
    DEFAULT: 'Actividad'
  };

  return (
    <article className="activity-item">
      <span className="activity-item__icon" aria-hidden="true">
        <HomeIcon name={(iconByType[actionType] || iconByType.DEFAULT) as any} size={16} />
      </span>
      <div className="activity-item__content">
        <p className="activity-item__description">
          <strong>{visibleAuthor}</strong>{' '}
          {labelByType[actionType] || actionType}
          {title && <> · <span>{visibleTitle}</span></>}
        </p>
        {subjectCode && <p className="activity-item__subject">{subjectCode}</p>}
        <div className="activity-item__footer">
          <time dateTime={createdAt}>{date}</time>
          <Link to={linkTo}>Ver</Link>
        </div>
      </div>
    </article>
  );
}
