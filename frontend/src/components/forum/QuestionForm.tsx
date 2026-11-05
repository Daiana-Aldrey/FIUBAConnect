import { readCsrfToken } from '../../api/csrf';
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
  const [files, setFiles] = useState<File[]>([]);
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

  const handleFileChange = (e: React.ChangeEvent<HTMLInputElement>) => {
    if (e.target.files) {
      const selected = Array.from(e.target.files);
      setFiles(prev => [...prev, ...selected]);
    }
  };

  const removeFile = (index: number) => {
    setFiles(prev => prev.filter((_, i) => i !== index));
  };

  const canSubmit =
    title.trim().length > 0 &&
    content.trim().length > 0 &&
    topicId !== '' &&
    (postType === 'MATERIAL' || Boolean(preselectedProfessorshipId || professorshipId)) &&
    (postType === 'QUESTION' || (materialKind !== '' && files.length > 0));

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
      if (postType === 'MATERIAL' && files.length === 0) missing.push('al menos un archivo adjunto');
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
        ...(postType === 'MATERIAL' ? { material_kind: materialKind } : {}),
      };

      // 1. Crear el post (Question o Material)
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

      const createdPost = await res.json();

      // Subir cada archivo adjunto a MinIO
      if (postType === 'MATERIAL' && files.length > 0) {
        for (const file of files) {
          const formData = new FormData();
          formData.append('file', file);

          const fileRes = await fetch(`/api/forums/posts/${createdPost.id}/files`, {
            method: 'POST',
            headers: {
              ...(readCsrfToken() ? { 'X-XSRF-TOKEN': readCsrfToken()! } : {}),
            },
            credentials: 'include',
            body: formData,
          });

          if (!fileRes.ok) {
            console.error('Error al subir el archivo adjunto:', file.name);
          }
        }
      }

      setTitle('');
      setContent('');
      setTopicId('');
      setMaterialKind('');
      setFiles([]);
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
            className={`interest-card${postType === 'QUESTION' ? ' interest-card--selected' : ''}`}
            aria-pressed={postType === 'QUESTION'}
            onClick={() => setPostType('QUESTION')}
          >
            <span className="interest-card__icon">
              <ChatIcon />
            </span>
            <span className="interest-card__label">Hacer una consulta</span>
            <span className="interest-card__check">
              {postType === 'QUESTION' && <CheckIcon size={16} />}
            </span>
          </button>
          <button
            type="button"
            className={`interest-card${postType === 'MATERIAL' ? ' interest-card--selected' : ''}`}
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
            <span className="field-label">
              Tema de la materia <span className="required-mark" aria-label="Obligatorio">*</span>
            </span>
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
          {postType === 'QUESTION' ? 'Detalle de tu consulta' : 'Descripción del material'}{' '}
          <span className="required-mark" aria-label="Obligatorio">*</span>
        </span>
        <textarea
          className="foros-textarea"
          placeholder={
            postType === 'QUESTION'
              ? 'Explicá qué intentaste plantear, qué error tenés o en qué parte te trabaste…'
              : 'Describí qué temas incluye el apunte, de qué cuatrimestre es o detalles relevantes…'
          }
          value={content}
          onChange={e => setContent(e.target.value)}
        />
      </label>

      {/* Campo para Subir Documentos en Materiales */}
      {postType === 'MATERIAL' && (
        <div className="foros-field">
          <span className="field-label">
            Documentos adjuntos <span className="required-mark" aria-label="Obligatorio">*</span>
          </span>
          <div className="foros-file-dropzone">
            <input
              type="file"
              id="file-upload-question-form"
              multiple
              accept=".pdf,.png,.jpg,.jpeg,.webp,.doc,.docx,.zip"
              onChange={handleFileChange}
              style={{ display: 'none' }}
            />
            <label htmlFor="file-upload-question-form" className="foros-btn-upload">
              Seleccionar archivos desde tu equipo
            </label>
          </div>

          {files.length > 0 && (
            <div className="foros-files-preview">
              {files.map((file, idx) => (
                <div key={idx} className="foros-file-item">
                  <span> {file.name} ({(file.size / (1024 * 1024)).toFixed(2)} MB)</span>
                  <button
                    type="button"
                    onClick={() => removeFile(idx)}
                    className="foros-btn-remove"
                    title="Quitar archivo"
                  >
                    ✕
                  </button>
                </div>
              ))}
            </div>
          )}
        </div>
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