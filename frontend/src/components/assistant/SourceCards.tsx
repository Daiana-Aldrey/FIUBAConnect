import { Link } from 'react-router-dom';
import { HomeIcon, type HomeIconName } from '../Icons';
import type { AssistantSource, PlatformAction } from '../../types/assistant';
import { renderTextWithArrows } from './inlineArrow';
import { isInternalRoute } from './safeRoute';

const TYPE_LABEL: Record<AssistantSource['type'], string> = {
  SUBJECT: 'Materia',
  MATERIAL: 'Material',
  POST: 'Publicación',
  RESOURCE: 'Recurso',
};

function iconFor(source: AssistantSource): HomeIconName {
  if (source.type === 'SUBJECT') return 'book';
  if (source.type === 'MATERIAL') return 'file';
  if (source.type === 'POST') return 'message';
  if (source.resourceKind === 'ACADEMIC_EVENT') return 'calendar';
  if (source.resourceKind === 'WORK_GROUP' || source.resourceKind === 'CONNECTION') return 'people';
  if (source.resourceKind === 'REVIEW') return 'bookmark';
  if (source.resourceKind === 'ACADEMIC_STATUS') return 'book';
  if (source.resourceKind === 'NOTIFICATION') return 'bell';
  if (source.resourceKind === 'CAMPUS_MAP') return 'map-pin';
  if (source.resourceKind === 'LIBRARY_ITEM') return 'bookmark';
  return 'campus';
}

export function SourceCard({ source, index }: { source: AssistantSource; index: number }) {
  if (!isInternalRoute(source.route)) return null;
  const typeLabel = TYPE_LABEL[source.type] ?? 'Recurso';

  return (
    <li>
      <Link to={source.route} className={`assistant-source assistant-source--${source.type.toLowerCase()}`}>
        <span className="assistant-source__icon"><HomeIcon name={iconFor(source)} size={18} /></span>
        <span className="assistant-source__body">
          <span className="assistant-source__meta">
            <span className="assistant-source__index">[{index}]</span>
            <span className="assistant-source__badge">{source.badge || typeLabel}</span>
            {source.subjectName && <span className="assistant-source__subject">{source.subjectName}</span>}
            {source.badge === 'Materia habilitada' ? (
              <span className="assistant-source__boost assistant-source__boost--eligible">
                <HomeIcon name="book" size={11} />Materia habilitada
              </span>
            ) : source.boostedByAcademicContext ? (
              <span className="assistant-source__boost">
                <HomeIcon name="sparkle" size={11} />De tus materias en curso
              </span>
            ) : null}
          </span>
          <strong className="assistant-source__title">{renderTextWithArrows(source.title, `t-${index}`)}</strong>
          {source.snippet && <span className="assistant-source__snippet">{renderTextWithArrows(source.snippet, `s-${index}`)}</span>}
        </span>
        <span className="assistant-source__go"><HomeIcon name="chevron" size={16} /></span>
      </Link>
    </li>
  );
}

export function SourceList({ sources }: { sources: AssistantSource[] }) {
  const visible = sources.filter((s) => isInternalRoute(s.route));
  if (visible.length === 0) return null;
  return (
    <section className="assistant-sources" aria-label="Fuentes en FIUBA Connect">
      <h3 className="assistant-sources__title">Fuentes en FIUBA Connect</h3>
      <ol className="assistant-sources__list">
        {sources.map((source, i) => (
          <SourceCard
            key={`${source.type}-${source.resourceKind ?? 'NONE'}-${source.id || 'idx'}-${i}`}
            source={source}
            index={i + 1}
          />
        ))}
      </ol>
    </section>
  );
}

export function SuggestedActions({ actions, emphasis = false }: { actions: PlatformAction[]; emphasis?: boolean }) {
  const visible = actions.filter((a) => isInternalRoute(a.route));
  if (visible.length === 0) return null;
  return (
    <div className="assistant-actions">
      <p className="assistant-actions__title">{emphasis ? 'Mientras tanto, podés:' : 'Podés seguir por acá:'}</p>
      <div className="assistant-actions__list">
        {visible.map((action) => (
          <Link
            key={`${action.actionType}-${action.route}`}
            to={action.route}
            className="button assistant-action"
            title={action.description}
          >
            <span className="assistant-action__content">
              <strong className="assistant-action__label">{action.label}</strong>
              {action.description && <small className="assistant-action__desc">{action.description}</small>}
            </span>
            <span className="assistant-action__arrow" aria-hidden="true">
              <HomeIcon name="arrow-right" size={16} />
            </span>
          </Link>
        ))}
      </div>
    </div>
  );
}
