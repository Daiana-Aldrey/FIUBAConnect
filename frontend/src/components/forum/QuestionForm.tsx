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
  availableProfessorships?: ProfessorshipOption[];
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
  availableProfessorships,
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
  const [loadingProfessorships, setLoadingProfessorships] = useState(false);
  const [professorshipsError, setProfessorshipsError] = useState(false);
  const [professorshipId, setProfessorshipId] = useState<string>(
    preselectedProfessorshipId ? String(preselectedProfessorshipId) : '',
  );
  const [files, setFiles] = useState<File[]>([]);
  const [previewUrl, setPreviewUrl] = useState<string | null>(null);
  const [submitting, setSubmitting] = useState(false);

  const [feedback, setFeedback] = useAutoDismiss<string | null>(null);
  const [formError, setFormError] = useState('');

  useEffect(() => {
    if (postType === 'QUESTION' && files.length > 0 && files[0].type.startsWith('image/')) {
      const url = URL.createObjectURL(files[0]);
      setPreviewUrl(url);
      return () => {
        URL.revokeObjectURL(url);
      };
    } else {
      setPreviewUrl(null);
    }
  }, [files, postType]);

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

    if (availableProfessorships?.length) {
      setProfessorships(availableProfessorships);
      setLoadingProfessorships(false);
      setProfessorshipsError(false);
      return;
    }

    let cancelled = false;
    setProfessorships([]);
    setLoadingProfessorships(true);
    setProfessorshipsError(false);
    fetch(`/api/forums/subjects/${encodeURIComponent(preselectedSubjectCode)}/professorships`, {
      credentials: 'include',
    })
      .then(res => {
        if (!res.ok) throw new Error('No se pudieron cargar las cátedras');
        return res.json() as Promise<ProfessorshipOption[]>;
      })
      .then(data => {
        if (!cancelled) setProfessorships(Array.isArray(data) ? data : []);
      })
      .catch(() => {
        if (!cancelled) {
          setProfessorships([]);
          setProfessorshipsError(true);
        }
      })
      .finally(() => {
        if (!cancelled) setLoadingProfessorships(false);
      });
    return () => {
      cancelled = true;
    };
  }, [preselectedSubjectCode, preselectedProfessorshipId, availableProfessorships]);

  const switchPostType = (newType: 'QUESTION' | 'MATERIAL') => {
    if (newType !== postType) {
      setPostType(newType);
      setFiles([]);
      setFormError('');
    }
  };

  const handleImageChange = (e: React.ChangeEvent<HTMLInputElement>) => {
    setFormError('');
    if (e.target.files && e.target.files[0]) {
      const selected = e.target.files[0];
      const maxBytes = 2 * 1024 * 1024; // 2 MB para fotos en consultas

      if (!selected.type.startsWith('image/') && !selected.name.match(/\.(png|jpe?g|webp)$/i)) {
        setFormError('Solo se permiten archivos de imagen (.png, .jpg, .jpeg o .webp).');
        e.target.value = '';
        return;
      }

      if (selected.size > maxBytes) {
        setFormError(
          `La foto "${selected.name}" supera el tamaño máximo permitido de 2 MB (pesa ${(selected.size / (1024 * 1024)).toFixed(2)} MB).`,
        );
        e.target.value = '';
        return;
      }

      setFiles([selected]);
      e.target.value = '';
    }
  };

  const handleFileChange = (e: React.ChangeEvent<HTMLInputElement>) => {
    setFormError('');
    if (e.target.files) {
      const selected = Array.from(e.target.files);
      const maxBytes = 15 * 1024 * 1024; // 15 MB para documentos de materiales
      const tooLarge = selected.find(f => f.size > maxBytes);
      if (tooLarge) {
        setFormError(
          `El archivo "${tooLarge.name}" supera el límite máximo de 15 MB (pesa ${(tooLarge.size / (1024 * 1024)).toFixed(2)} MB).`,
        );
        e.target.value = '';
        return;
      }
      setFiles(prev => [...prev, ...selected]);
      e.target.value = '';
    }
  };

  const removeFile = (index: number) => {
    setFormError('');
    setFiles(prev => prev.filter((_, i) => i !== index));
  };

  const descriptionTooLong = content.length > 4000;

  const canSubmit =
    title.trim().length > 0 &&
    content.trim().length > 0 &&
    !descriptionTooLong &&
    topicId !== '' &&
    (postType === 'MATERIAL' || Boolean(preselectedProfessorshipId || professorshipId)) &&
    (postType === 'QUESTION' || (materialKind !== '' && files.length > 0));

  const handleSubmit = async (e: FormEvent) => {
    e.preventDefault();
    if (submitting) return;

    if (!canSubmit) {
      const missing: string[] = [];
      if (!title.trim()) missing.push('título');
      if (!content.trim()) missing.push('detalle');
      if (!topicId) missing.push('tema');
      if (postType === 'QUESTION' && !preselectedProfessorshipId && !professorshipId) {
        missing.push('cátedra');
      }
      if (postType === 'MATERIAL' && !materialKind) missing.push('clasificación');
      if (postType === 'MATERIAL' && files.length === 0) missing.push('al menos un archivo adjunto');
      setFormError(`Falta completar: ${missing.join(', ')}.`);
      return;
    }

    setSubmitting(true);
    setFeedback(null);
    setFormError('');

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
      if (files.length > 0) {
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
            const errData = await fileRes.json().catch(() => null);
            const msg = errData?.message || `Error al subir el archivo adjunto: ${file.name}`;
            console.error('Error al subir el archivo adjunto:', file.name, errData);
            throw new Error(msg);
          }
        }
      }

      setTitle('');
      setContent('');
      setTopicId('');
      setMaterialKind('');
      setFiles([]);
      setFeedback(
        postType === 'QUESTION'
          ? '¡Consulta publicada con éxito!'
          : '¡Material compartido con la comunidad!',
      );
      onSuccess?.();
    } catch (err) {
      setFormError(err instanceof Error ? err.message : 'Error al crear la publicación.');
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
            onClick={() => switchPostType('QUESTION')}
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
            onClick={() => switchPostType('MATERIAL')}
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
              Tema de la materia {!topicId && <span className="required-tag">Obligatorio</span>}
            </span>
            <div className="foros-select-wrapper">
              <select
                className="foros-select"
                value={topicId}
                onChange={e => {
                  setTopicId(e.target.value);
                  setFormError('');
                }}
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
                {!materialKind && <span className="required-tag">Obligatorio</span>}
            </span>
            <div className="foros-select-wrapper">
              <select
                className="foros-select"
                value={materialKind}
                onChange={e => {
                  setMaterialKind(e.target.value);
                  setFormError('');
                }}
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
            Cátedra {!professorshipId && <span className="required-tag">Obligatorio</span>}
          </span>
          <div className="foros-select-wrapper">
            <select
              className="foros-select"
              value={professorshipId}
              onChange={e => {
                setProfessorshipId(e.target.value);
                setFormError('');
              }}
            >
              <option value="" disabled>
                {loadingProfessorships
                  ? 'Cargando cátedras…'
                  : professorshipsError
                    ? 'No se pudieron cargar las cátedras'
                    : professorships.length === 0
                      ? 'No hay cátedras disponibles'
                      : 'Elegí una cátedra'}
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
            {professorshipsError && (
              <p className="forum-field-error-slot" role="status">
                No se pudieron cargar las cátedras. Recargá la página e intentá nuevamente.
              </p>
            )}
        </label>
      )}

      {/* Campo Título */}
      <label className="foros-field">
        <span className="field-label">
          Título {!title.trim() && <span className="required-tag">Obligatorio</span>}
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
          onChange={e => {
            setTitle(e.target.value);
            setFormError('');
          }}
          maxLength={140}
        />
      </label>

      {/* Campo Contenido */}
      <label className="foros-field">
        <span className="field-label">
          {postType === 'QUESTION' ? 'Detalle de tu consulta' : 'Descripción del material'}{' '}
          {!content.trim() && <span className="required-tag">Obligatorio</span>}
        </span>
        <textarea
          className="foros-textarea"
          placeholder={
            postType === 'QUESTION'
              ? 'Explicá qué intentaste plantear, qué error tenés o en qué parte te trabaste…'
              : 'Describí qué temas incluye el apunte, de qué cuatrimestre es o detalles relevantes…'
          }
          aria-invalid={descriptionTooLong || undefined}
          aria-describedby={descriptionTooLong ? 'material-description-error' : undefined}
          maxLength={4000}
          value={content}
          onChange={e => {
            setContent(e.target.value);
            setFormError('');
          }}
        />
        <small>{content.length}/4000 caracteres<strong role="status">{content.length === 4000 ? ' · Llegaste al límite.' : ''}</strong></small>
        {descriptionTooLong && (
          <span id="material-description-error" className="inline-error-message" role="alert">
            La descripción no puede superar los 4000 caracteres.
          </span>
        )}
      </label>

      {/* Campo para Subir Foto en Consultas */}
      {postType === 'QUESTION' && (
        <div className="foros-field">
          <span className="field-label">
            Adjuntar imagen {files.length === 0 && <span className="opcional-tag">Opcional</span>}
          </span>
          <p className="field-hint" style={{ fontSize: '0.825rem', color: 'var(--color-muted)', margin: '0 0 8px 0' }}>
            Podés adjuntar una foto de tu ejercicio o captura del problema (JPG, PNG o WEBP, máx. 2 MB).
          </p>

          {files.length === 0 ? (
            <div className="foros-file-dropzone">
              <input
                type="file"
                id="file-upload-question-image"
                accept="image/png,image/jpeg,image/webp,image/jpg"
                onChange={handleImageChange}
                style={{ display: 'none' }}
              />
              <label htmlFor="file-upload-question-image" className="foros-btn-upload">
                <HomeIcon name="plus" size={16} />
                <span>Seleccionar foto desde tu equipo (máx. 2 MB)</span>
              </label>
            </div>
          ) : (
            <div className="foros-image-preview-card">
              <div className="foros-image-preview-info">
                {previewUrl && (
                  <img
                    src={previewUrl}
                    alt="Vista previa"
                    className="foros-image-preview-thumb"
                  />
                )}
                <div className="foros-image-preview-details">
                  <strong className="foros-image-preview-name">{files[0].name}</strong>
                  <span className="foros-image-preview-size">
                    {(files[0].size / (1024 * 1024)).toFixed(2)} MB
                  </span>
                </div>
              </div>
              <button
                type="button"
                onClick={() => removeFile(0)}
                className="foros-btn-remove"
                title="Quitar foto"
                aria-label="Quitar foto"
              >
                <HomeIcon name="x" size={14} />
              </button>
            </div>
          )}
        </div>
      )}

      {/* Campo para Subir Documentos en Materiales */}
      {postType === 'MATERIAL' && (
        <div className="foros-field">
          <span className="field-label">
            Documentos adjuntos {files.length === 0 && <span className="required-tag">Obligatorio</span>}
          </span>
          <p className="field-hint" style={{ fontSize: '0.825rem', color: 'var(--color-muted)', margin: '0 0 8px 0' }}>
            Archivos del recurso (PDF, imágenes, Word o ZIP, máx. 15 MB por archivo).
          </p>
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
              <HomeIcon name="plus" size={16} />
              <span>Seleccionar archivos desde tu equipo (máx. 15 MB)</span>
            </label>
          </div>

          {files.length > 0 && (
            <div className="foros-files-preview">
              {files.map((file, idx) => (
                <div key={idx} className="foros-file-item">
                  <span className="foros-file-item-info">
                    <HomeIcon name="file" size={16} />
                    <span>{file.name} ({(file.size / (1024 * 1024)).toFixed(2)} MB)</span>
                  </span>
                  <button
                    type="button"
                    onClick={() => removeFile(idx)}
                    className="foros-btn-remove"
                    title="Quitar archivo"
                    aria-label="Quitar archivo"
                  >
                    <HomeIcon name="x" size={14} />
                  </button>
                </div>
              ))}
            </div>
          )}
        </div>
      )}

      <div className="foros-form-error-slot" aria-live="polite">
        {formError && <p className="inline-error-message" role="alert">{formError}</p>}
      </div>
      {feedback && <div className="toast-notification toast-notification--success" role="status">{feedback}</div>}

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