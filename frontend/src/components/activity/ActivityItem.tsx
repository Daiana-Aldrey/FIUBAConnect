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

  const author = metadata?.target_author || metadata?.author || 'Tú';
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
    EXCHANGE_REQUEST_SENT: 'people',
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
    FILE_UPLOADED: 'Subiste archivo',
    REVIEW_PUBLISHED: 'Publicaste review',
    CONNECTION_REQUEST_SENT: 'Solicitaste conexión',
    CONNECTION_ACCEPTED: 'Conexión aceptada',
    CONNECTION_REJECTED: 'Solicitud rechazada',
    EXCHANGE_REQUEST_SENT: 'Publicaste un cambio de comisión',
    MATCH_FOUND: 'Nuevo match',
    AGENDA_EVENT_CREATED: 'Evento de agenda',
    DEFAULT: 'Actividad'
  };

  const targetUserName = metadata?.target_user_name || null;

  let displayLabel: string;
  let showTitle = false;
  let linkOverride: string | null = null;

  if (actionType === 'CONNECTION_REQUEST_SENT') {
    displayLabel = `Solicitaste conectar con ${targetUserName || 'un usuario'}`;
    linkOverride = targetUserName ? `/perfil/${metadata?.target_user_id ?? ''}` : null;
  } else if (actionType === 'CONNECTION_ACCEPTED') {
    displayLabel = `${targetUserName || 'Un usuario'} aceptó tu solicitud`;
    linkOverride = targetUserName ? `/perfil/${metadata?.target_user_id ?? ''}` : null;
  } else if (actionType === 'CONNECTION_REJECTED') {
    displayLabel = `${targetUserName || 'Un usuario'} rechazó tu solicitud`;
  } else if (actionType === 'EXCHANGE_REQUEST_SENT') {
    displayLabel = `Publicaste un cambio de comisión en ${subjectCode || 'una materia'}`;
    linkOverride = `/vida-universitaria/cambio-comision`;
    showTitle = false;
  } else {
    const baseLabel = labelByType[actionType] || actionType;
    const subjectLabel = subjectCode ? ` en ${subjectCode}` : ' en una publicación';
    displayLabel = `${baseLabel}${subjectLabel}`;
    showTitle = true;
  }

  const cleanTitle = metadata?.target_title || metadata?.title || '';
  const sanitizedTitle = cleanTitle.replace(/#\d+\b/g, '').trim();

  return (
    <article className="activity-item">
      <span className="activity-item__icon" aria-hidden="true">
        <HomeIcon name={(iconByType[actionType] || iconByType.DEFAULT) as any} size={16} />
      </span>
      <div className="activity-item__content">
        <p className="activity-item__description">
          <strong>{visibleAuthor}</strong>{' '}
          {displayLabel}
          {showTitle && sanitizedTitle && <> · <span>{sanitizedTitle}</span></>}
        </p>
        <div className="activity-item__footer">
          <time dateTime={createdAt}>{date}</time>
          <Link to={linkOverride ?? linkTo}>Ver</Link>
        </div>
      </div>
    </article>
  );
}
