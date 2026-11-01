// src/components/forum/QuestionForm.tsx
import { useEffect, useState, type FormEvent } from 'react';
import { useAutoDismiss } from '../../hooks/useAutoDismiss';
import HomeIcon from '../HomeIcon';
import { BookIcon, ChatIcon, CheckIcon, ChevronDownIcon } from '../Icons';
import '../../styles/interests.css';
import '../../styles/foros.css';

interface TopicOption {
  id: number;
  name: string;
}

interface ProfessorshipOption {
  id: number;
  name: string;
}

interface QuestionFormProps {
  preselectedSubjectCode: string;
  preselectedProfessorshipId?: number;
  onSuccess?: () => void;
  onCancel?: () => void;
}

const MATERIAL_KINDS = [
  { value: 'APUNTE', label: 'Apunte de clase' },
  { value: 'RESUMEN', label: 'Resumen' },
  { value: 'EJERCICIO_RESUELTO', label: 'Examen resuelto' },
  { value: 'OTRO', label: 'Otro' },
];

function readCsrfToken() {
  const match = document.cookie.match(/(?:^|;\s*)XSRF-TOKEN=([^;]+)/);
  return match ? decodeURIComponent(match[1]) : null;
}

export default function QuestionForm({
  preselectedSubjectCode,
  preselectedProfessorshipId,
  onSuccess,
  onCancel,
}: QuestionFormProps) {
  const [postType, setPostType] = useState<'QUESTION' | 'MATERIAL'>('QUESTION');
  const [title, setTitle] = useState('');
  const [content, setContent] = useState('');
  const [topicId, setTopicId] = useState<string>('');
  const [materialKind, setMaterialKind] = useState<string>('');
  const [topics, setTopics] = useState<TopicOption[]>([]);
  const [professorships, setProfessorships] = useState<ProfessorshipOption[]>([]);
  const [professorshipId, setProfessorshipId] = useState<string>(
    preselectedProfessorshipId ? String(preselectedProfessorshipId) : '',
  );
  const [links, setLinks] = useState('');
  const [submitting, setSubmitting] = useState(false);

  const [feedback, setFeedback] = useAutoDismiss<{
    type: 'success' | 'error';
    text: string;
  } | null>(null);

  useEffect(() => {
    let cancelled = false;
    fetch(`/api/forums/subjects/${encodeURIComponent(preselectedSubjectCode)}/topics`, {
      credentials: 'include',
    })
      .then(res => (res.ok ? res.json() : []))
      .then((data: TopicOption[]) => {
        if (!cancelled && Array.isArray(data)) setTopics(data);
      })
      .catch(() => {
        if (!cancelled) setTopics([]);
      });
    return () => {
      cancelled = true;
    };
  }, [preselectedSubjectCode]);

  useEffect(() => {
    if (preselectedProfessorshipId) {
      setProfessorshipId(String(preselectedProfessorshipId));
      setProfessorships([]);
      return;
    }

    fetch(`/api/forums/subjects/${encodeURIComponent(preselectedSubjectCode)}/professorships`, {
      credentials: 'include',
    })
      .then(res => (res.ok ? res.json() : []))
      .then((data: ProfessorshipOption[]) => setProfessorships(Array.isArray(data) ? data : []))
      .catch(() => setProfessorships([]));
  }, [preselectedSubjectCode, preselectedProfessorshipId]);

  const canSubmit =
    title.trim().length > 0 &&
    content.trim().length > 0 &&
    topicId !== '' &&
    (postType === 'MATERIAL' || Boolean(preselectedProfessorshipId || professorshipId)) &&
    (postType === 'QUESTION' ||
      (materialKind !== '' &&
        links.trim() !== ''));

  const handleSubmit = async (e: FormEvent) => {
    e.preventDefault();
    if (submitting) return;

    if (!canSubmit) {
      const missing: string[] = [];
      if (!title.trim()) missing.push('un título');
      if (!content.trim()) missing.push('un detalle');
      if (!topicId) missing.push('un tema');
      if (postType === 'QUESTION' && !preselectedProfessorshipId && !professorshipId) {
        missing.push('una cátedra');
      }
      if (postType === 'MATERIAL' && !materialKind) missing.push('una clasificación');
      if (postType === 'MATERIAL' && !links.trim()) missing.push('un enlace');
      setFeedback({
        type: 'error',
        text: `Completá ${missing.join(', ')}.`,
      });
      return;
    }

    setSubmitting(true);
    setFeedback(null);

    try {
      const payload = {
        subject_code: preselectedSubjectCode,
        professorship_id:
          postType === 'QUESTION'
            ? Number(preselectedProfessorshipId ?? professorshipId)
            : professorshipId
              ? Number(professorshipId)
              : null,
        title: title.trim(),
        body: content.trim(),
        topic_id: Number(topicId),
        ...(postType === 'MATERIAL'
          ? {
              material_kind: materialKind,
              links: links
                .split(/\s+/)
                .map(link => link.trim())
                .filter(Boolean),
            }
          : {}),
      };

      const res = await fetch(
        postType === 'QUESTION' ? '/api/forums/posts/questions' : '/api/forums/posts/materials',
        {
        method: 'POST',
        headers: {
          'Content-Type': 'application/json',
          ...(readCsrfToken() ? { 'X-XSRF-TOKEN': readCsrfToken()! } : {}),
        },
        credentials: 'include',
        body: JSON.stringify(payload),
        },
      );

      if (!res.ok) {
        const error = await res.json().catch(() => null);
        const details = error?.errors
          ?.map((item: { message?: string }) => item.message)
          .filter(Boolean)
          .join(' ');
        throw new Error(details || 'No pudimos publicar tu mensaje. Intentá nuevamente.');
      }

      setTitle('');
      setContent('');
      setTopicId('');
      setMaterialKind('');
      setLinks('');
      setFeedback({
        type: 'success',
        text:
          postType === 'QUESTION'
            ? '¡Consulta publicada con éxito!'
            : '¡Material compartido con la comunidad!',
      });
      onSuccess?.();
    } catch (err) {
      setFeedback({
        type: 'error',
        text: err instanceof Error ? err.message : 'Error al crear la publicación.',
      });
    } finally {
      setSubmitting(false);
    }
  };

  return (
    <form className="foros-form" onSubmit={handleSubmit} noValidate>
      {/* Selector de Tipo al estilo InterestsStep */}
      <div className="foros-field">
        <span className="field-label">¿Qué querés compartir?</span>
        <div className="foros-type-grid" role="radiogroup" aria-label="Tipo de publicación">
          <button
            type="button"
            className={`interest-card${postType === 'QUESTION' ? ' interest-card--selected' : ''}`} aria-pressed={postType === 'QUESTION'} onClick={() => setPostType('QUESTION')} > <span className="interest-card__icon"> <ChatIcon /> </span> <span className="interest-card__label">Hacer una consulta</span> <span className="interest-card__check"> {postType === 'QUESTION' && <CheckIcon size={16} />} </span> </button>  <button type="button" className={`interest-card${postType === 'MATERIAL' ? ' interest-card--selected' : ''}`}
            aria-pressed={postType === 'MATERIAL'}
            onClick={() => setPostType('MATERIAL')}
          >
            <span className="interest-card__icon">
              <BookIcon />
            </span>
            <span className="interest-card__label">Subir material o apunte</span>
            <span className="interest-card__check">
              {postType === 'MATERIAL' && <CheckIcon size={16} />}
            </span>
          </button>
        </div>
      </div>

      {/* Fila de Selectores: Tema y Clasificación */}
      <div className="foros-form-row">
        {topics.length > 0 && (
          <label className="foros-field">
            <span className="field-label">Tema de la materia <span className="required-mark" aria-label="Obligatorio">*</span></span>
            <div className="foros-select-wrapper">
              <select
                className="foros-select"
                value={topicId}
                onChange={e => setTopicId(e.target.value)}
              >
                <option value="" disabled>
                  Elegí un tema
                </option>
                {topics.map(t => (
                  <option key={t.id} value={t.id}>
                    {t.name}
                  </option>
                ))}
              </select>
              <span className="foros-select-icon">
                <ChevronDownIcon />
              </span>
            </div>
          </label>
        )}

        {postType === 'MATERIAL' && (
          <label className="foros-field">
            <span className="field-label">
              Clasificación del material{' '}
              <span className="required-mark" aria-label="Obligatorio">*</span>
            </span>
            <div className="foros-select-wrapper">
              <select
                className="foros-select"
                value={materialKind}
                onChange={e => setMaterialKind(e.target.value)}
              >
                <option value="" disabled>
                  Elegí una clasificación
                </option>
                {MATERIAL_KINDS.map(kind => (
                  <option key={kind.value} value={kind.value}>
                    {kind.label}
                  </option>
                ))}
              </select>
              <span className="foros-select-icon">
                <ChevronDownIcon />
              </span>
            </div>
          </label>
        )}
      </div>

      {postType === 'QUESTION' && !preselectedProfessorshipId && (
        <label className="foros-field">
          <span className="field-label">
            Cátedra <span className="required-mark" aria-label="Obligatorio">*</span>
          </span>
          <div className="foros-select-wrapper">
            <select
              className="foros-select"
              value={professorshipId}
              onChange={e => setProfessorshipId(e.target.value)}
            >
              <option value="" disabled>
                Elegí una cátedra
              </option>
              {professorships.map(professorship => (
                <option key={professorship.id} value={professorship.id}>
                  {professorship.name}
                </option>
              ))}
            </select>
            <span className="foros-select-icon">
              <ChevronDownIcon />
            </span>
          </div>
        </label>
      )}

      {/* Campo Título */}
      <label className="foros-field">
        <span className="field-label">
          Título <span className="required-mark" aria-label="Obligatorio">*</span>
        </span>
        <input
          type="text"
          className="foros-input"
          placeholder={
            postType === 'QUESTION'
              ? 'Ej: Duda con el ejercicio 4 de la guía de concurrencia…'
              : 'Ej: Resumen completo para el primer parcial + ejercicios resueltos…'
          }
          value={title}
          onChange={e => setTitle(e.target.value)}
          maxLength={140}
        />
      </label>

      {/* Campo Contenido */}
      <label className="foros-field">
        <span className="field-label">
          {postType === 'QUESTION' ? 'Detalle de tu consulta' : 'Descripción o enlace al material'}{' '}
          <span className="required-mark" aria-label="Obligatorio">*</span>
        </span>
        <textarea
          className="foros-textarea"
          placeholder={
            postType === 'QUESTION'
              ? 'Explicá qué intentaste plantear, qué error tenés o en qué parte te trabaste…'
              : 'Describí qué temas incluye el apunte, de qué cuatrimestre es y pegá los enlaces correspondientes…'
          }
          value={content}
          onChange={e => setContent(e.target.value)}
        />
      </label>

      {postType === 'MATERIAL' && (
        <label className="foros-field">
          <span className="field-label">
            Enlace al material <span className="required-mark" aria-label="Obligatorio">*</span>
          </span>
          <input
            type="url"
            className="foros-input"
            placeholder="ejemplo.com/apunte o https://ejemplo.com/apunte"
            value={links}
            onChange={e => setLinks(e.target.value)}
          />
        </label>
      )}

      {feedback && (
        <div
          className={`toast-notification toast-notification--${feedback.type}`}
          role="alert"
        >
          {feedback.text}
        </div>
      )}

      <div className="foros-form-actions">
        {onCancel && (
          <button
            type="button"
            className="btn btn--secondary"
            disabled={submitting}
            onClick={onCancel}
          >
            Cancelar
          </button>
        )}
        <button type="submit" className="button save-plan-btn" disabled={submitting}>
          <HomeIcon name="plus" size={16} />
          {submitting
            ? 'Publicando…'
            : postType === 'QUESTION'
            ? 'Publicar consulta'
            : 'Compartir material'}
        </button>
      </div>
    </form>
  );
}