import { Link } from 'react-router-dom';
import { HomeIcon } from '../Icons';
import ForumRichText from '../forum/ForumRichText';
import {
  formatTimeLabel,
  getActivityCategory,
  normalizeActivityItems,
  type ActivityItemDto,
} from './activityGrouping';
import './activity-item.css';

function shorten(text: string, limit: number): string {
  const characters = Array.from(text);
  return characters.length > limit ? characters.slice(0, limit - 1).join('').trimEnd() + '…' : text;
}

export default function ActivityItem({ item, compact = false }: { item: ActivityItemDto; compact?: boolean }) {
  const [normalized] = normalizeActivityItems([item], true);
  if (!normalized) return null;

  const category = getActivityCategory(item.actionType);
  const iconName =
    category === 'comentarios'
      ? 'message'
      : item.actionType === 'EXCHANGE_REQUEST_SENT' || item.actionType === 'MATCH_FOUND'
        ? 'swap'
        : item.actionType.startsWith('CONNECTION_')
          ? 'people'
          : item.actionType === 'REVIEW_PUBLISHED'
            ? 'book'
            : item.actionType === 'AGENDA_EVENT_CREATED'
              ? 'calendar'
              : item.actionType === 'FILE_UPLOADED'
                ? 'file'
                : 'message';

  const date = new Date(item.createdAt).toLocaleDateString('es-AR', {
    day: 'numeric',
    month: 'short',
    hour: '2-digit',
    minute: '2-digit',
  });
  const timeShort = formatTimeLabel(item.createdAt);

  const subjectTag = normalized.subjectCode
    ? (normalized.subjectName && !compact
        ? `${normalized.subjectCode} · ${normalized.subjectName}`
        : normalized.subjectCode)
    : null;

  const titleText = compact ? shorten(normalized.targetTitle, 64) : normalized.targetTitle;
  const quoteText = compact && normalized.quotePreview
    ? shorten(normalized.quotePreview, 72)
    : normalized.quotePreview;

  return (
    <article className="activity-item">
      <span className={`activity-item__icon activity-item__icon--${category}`} aria-hidden="true">
        <HomeIcon name={iconName as any} size={16} />
      </span>
      <div className="activity-item__content">
        <p className="activity-item__description">
          <span className="activity-item__verb">{normalized.actionVerb}</span>{' '}
          {subjectTag && (
            <>
              <span className="activity-item__subject-badge">{subjectTag}</span>{' '}
            </>
          )}
          <strong>&ldquo;{titleText}&rdquo;</strong>
        </p>
        {quoteText && !compact && (
          <div className="activity-item__quote">
            <ForumRichText content={quoteText} compact />
          </div>
        )}
        <div className="activity-item__footer">
          <time dateTime={item.createdAt}>{compact ? `${date}${timeShort ? '' : ''}` : date}</time>
          <Link to={normalized.linkTo}>Ver</Link>
        </div>
      </div>
    </article>
  );
}
