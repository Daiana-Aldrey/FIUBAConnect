import { Link } from 'react-router-dom';
import { HomeIcon } from '../Icons';

interface ActivityItemDto {
  id: number;
  actionType: string;
  targetType: string;
  targetId: number;
  subjectCode: string | null;
  metadata: Record<string, any>;
  createdAt: string;
}

export default function ActivityItem({ item }: { item: ActivityItemDto }) {
  const {
    actionType,
    targetId,
    subjectCode,
    metadata,
    createdAt
  } = item;

  const title = metadata?.target_title || metadata?.title || 'Publicación';
  const author = metadata?.target_author || metadata?.author || 'Tú';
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
    <article
      style={{
        display: 'flex',
        alignItems: 'center',
        gap: 8,
        padding: '4px 8px',
        fontSize: '0.8rem',
        color: 'var(--color-text)',
        borderBottom: '1px solid var(--color-border)'
      }}
    >
      <span style={{ color: 'var(--color-accent)', display: 'flex', alignItems: 'center' }}>
        <HomeIcon name={(iconByType[actionType] || iconByType.DEFAULT) as any} size={14} />
      </span>
      <span style={{ fontWeight: 600, whiteSpace: 'nowrap' }}>{author}</span>
      <span style={{ whiteSpace: 'nowrap' }}>{labelByType[actionType] || actionType}</span>
      {title && (
        <span style={{ whiteSpace: 'nowrap' }}>"{title}"</span>
      )}
      {subjectCode && (
        <span style={{ whiteSpace: 'nowrap' }}>{subjectCode}</span>
      )}
      <span style={{ color: 'var(--color-muted)', fontSize: '0.75rem', whiteSpace: 'nowrap' }}>{date}</span>
      <div style={{ marginLeft: 'auto' }}>
        <Link
          to={linkTo}
          style={{ fontSize: '0.75rem', color: 'var(--color-accent)', textDecoration: 'none', whiteSpace: 'nowrap' }}
        >
          Ver
        </Link>
      </div>
    </article>
  );
}
