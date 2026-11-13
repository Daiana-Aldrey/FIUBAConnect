import { readCsrfToken } from '../../api/csrf';
import { useEffect, useState, type FormEvent } from 'react';
import { useAutoDismiss } from '../../hooks/useAutoDismiss';
import HomeIcon from '../HomeIcon';
import { ChevronDownIcon } from '../Icons';
import '../../styles/interests.css';
import '../../styles/foros.css';

interface ProfessorshipOption {
  id: number;
  name: string;
}

interface TagOption {
  id: number;
  slug: string;
  display_name: string;
  usage_count: number;
}

interface QuestionFormProps {
  preselectedSubjectCode: string;
  preselectedProfessorshipId?: number;
  availableProfessorships?: ProfessorshipOption[];
  onSuccess?: () => void;
  onCancel?: () => void;
}

export default function QuestionForm({
  preselectedSubjectCode,
  preselectedProfessorshipId,
  availableProfessorships,
  onSuccess,
  onCancel,
}: QuestionFormProps) {
  const [title, setTitle] = useState('');
  const [content, setContent] = useState('');
  const [professorships, setProfessorships] = useState<ProfessorshipOption[]>([]);
  const [loadingProfessorships, setLoadingProfessorships] = useState(false);
  const [professorshipsError, setProfessorshipsError] = useState(false);
  const [professorshipId, setProfessorshipId] = useState<string>(
    preselectedProfessorshipId ? String(preselectedProfessorshipId) : '',
  );
  const [files, setFiles] = useState<File[]>([]);
  const [selectedTags, setSelectedTags] = useState<string[]>([]);
  const [topicTags, setTopicTags] = useState<TagOption[]>([]);
  const [existingTags, setExistingTags] = useState<TagOption[]>([]);
  const [links, setLinks] = useState<string[]>(['']);
  const [submitting, setSubmitting] = useState(false);

  const [feedback, setFeedback] = useAutoDismiss<string | null>(null);
  const [formError, setFormError] = useState('');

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

  // Cargar temas de la materia y tags existentes de esa materia
  useEffect(() => {
    let cancelled = false;

    // Temas de la materia
    fetch(`/api/forums/subjects/${encodeURIComponent(preselectedSubjectCode)}/topics`, {
      credentials: 'include',
    })
      .then(res => {
        if (!res.ok) return [];
        return res.json() as Promise<{ id: number; name: string }[]>;
      })
      .then(data => {
        if (!cancelled) {
          setTopicTags(
            (Array.isArray(data) ? data : []).map(t => ({
              id: t.id,
              slug: t.name.toLowerCase().replace(/\s+/g, '-'),
              display_name: t.name,
              usage_count: 0,
            }))
          );
        }
      })
      .catch(() => {
        if (!cancelled) setTopicTags([]);
      });

    // Tags existentes de la materia
    fetch(`/api/forums/tags?subject_code=${encodeURIComponent(preselectedSubjectCode)}`, {
      credentials: 'include',
    })
      .then(res => {
        if (!res.ok) return [];
        return res.json() as Promise<TagOption[]>;
      })
      .then(data => {
        if (!cancelled) setExistingTags(Array.isArray(data) ? data : []);
      })
      .catch(() => {
        if (!cancelled) setExistingTags([]);
      });

    return () => {
      cancelled = true;
    };
  }, [preselectedSubjectCode]);

  const handleFileChange = (e: React.ChangeEvent<HTMLInputElement>) => {
    setFormError('');
    if (e.target.files) {
      const selected = Array.from(e.target.files);
      const maxBytes = 15 * 1024 * 1024;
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
    !descriptionTooLong;

  const toggleTag = (tag: string) => {
    setSelectedTags(prev =>
      prev.includes(tag) ? prev.filter(t => t !== tag) : [...prev, tag],
    );
  };

  const isTagSelected = (tag: string) => selectedTags.includes(tag);

  const handleSubmit = async (e: FormEvent) => {
    e.preventDefault();
    if (submitting) return;

    if (!canSubmit) {
      const missing: string[] = [];
      if (!title.trim()) missing.push('título');
      if (!content.trim()) missing.push('detalle');
      setFormError(`Falta completar: ${missing.join(', ')}.`);
      return;
    }

    setSubmitting(true);
    setFeedback(null);
    setFormError('');

    try {
      const payload = {
        subject_code: preselectedSubjectCode,
        professorship_id: professorshipId ? Number(professorshipId) : null,
        title: title.trim(),
        body: content.trim(),
        tags: selectedTags,
        links: links.map(l => l.trim()).filter(Boolean),
      };

      const res = await fetch('/api/forums/posts', {
        method: 'POST',
        headers: {
          'Content-Type': 'application/json',
          ...(readCsrfToken() ? { 'X-XSRF-TOKEN': readCsrfToken()! } : {}),
        },
        credentials: 'include',
        body: JSON.stringify(payload),
      });

      if (!res.ok) {
        const error = await res.json().catch(() => null);
        const details = error?.errors
          ?.map((item: { message?: string }) => item.message)
          .filter(Boolean)
          .join(' ');
        throw new Error(details || 'No pudimos publicar tu mensaje. Intentá nuevamente.');
      }

      const createdPost = await res.json();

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
      setSelectedTags([]);
      setLinks(['']);
      setFiles([]);
      setFeedback('¡Publicación compartida con la comunidad!');
      onSuccess?.();
    } catch (err) {
      setFormError(err instanceof Error ? err.message : 'Error al crear la publicación.');
    } finally {
      setSubmitting(false);
    }
  };

  return (
    <form className="foros-form" onSubmit={handleSubmit} noValidate>
      {/* Campo Título */}
      <label className="foros-field">
        <span className="field-label">
          Título {!title.trim() && <span className="required-tag">Obligatorio</span>}
        </span>
        <input
          type="text"
          className="foros-input"
          placeholder="Ej: Duda con el ejercicio 4 de la guía de concurrencia…"
          value={title}
          onChange={e => {
            setTitle(e.target.value);
            setFormError('');
          }}
          maxLength={140}
        />
      </label>

      {/* Tags (tipo de publicación, temas de la materia y tags existentes) */}
      <div className="foros-field">
        <span className="field-label">Etiquetas</span>
        <div className="foros-tag-groups">
          {/* Tipo de publicación */}
          <div className="foros-tag-group">
            <span className="foros-tag-group-label">Tipo</span>
            <div className="foros-tag-chips">
              {['Consulta', 'Material'].map(tag => (
                <button
                  key={tag}
                  type="button"
                  className={`foros-tag-chip${isTagSelected(tag) ? ' foros-tag-chip--selected' : ''}`}
                  onClick={() => toggleTag(tag)}
                >
                  {tag}
                </button>
              ))}
            </div>
          </div>

          {/* Temas de la materia */}
          {topicTags.length > 0 && (
            <div className="foros-tag-group">
              <span className="foros-tag-group-label">Temas</span>
              <div className="foros-tag-chips">
                {topicTags.map(tag => (
                  <button
                    key={tag.id}
                    type="button"
                    className={`foros-tag-chip${isTagSelected(tag.display_name) ? ' foros-tag-chip--selected' : ''}`}
                    onClick={() => toggleTag(tag.display_name)}
                  >
                    #{tag.display_name}
                  </button>
                ))}
              </div>
            </div>
          )}

          {/* Tags existentes de la materia */}
          {existingTags.length > 0 && (
            <div className="foros-tag-group">
              <span className="foros-tag-group-label">Tags existentes</span>
              <div className="foros-tag-chips">
                {existingTags.map(tag => (
                  <button
                    key={tag.id}
                    type="button"
                    className={`foros-tag-chip${isTagSelected(tag.display_name) ? ' foros-tag-chip--selected' : ''}`}
                    onClick={() => toggleTag(tag.display_name)}
                  >
                    #{tag.display_name}
                  </button>
                ))}
              </div>
            </div>
          )}
        </div>
      </div>

      {!preselectedProfessorshipId && (
        <label className="foros-field">
          <span className="field-label">
            Cátedra (opcional){!professorshipId && <span className="opcional-tag">Opcional</span>}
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

      {/* Campo Contenido */}
      <label className="foros-field">
        <span className="field-label">
          Cuerpo de la publicación{!content.trim() && <span className="required-tag">Obligatorio</span>}
        </span>
        <textarea
          className="foros-textarea"
          placeholder='Explicá qué intentaste plantear, qué error tenés o qué querés compartir…'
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

      {/* Archivos adjuntos (opcional) */}
      <div className="foros-field">
        <span className="field-label">
          Archivos adjuntos{files.length === 0 && <span className="opcional-tag">Opcional</span>}
        </span>
        <p className="field-hint" style={{ fontSize: '0.825rem', color: 'var(--color-muted)', margin: '0 0 8px 0' }}>
          PDFs, imágenes, Word, ZIP u otros (máx. 15 MB por archivo).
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
          {submitting ? 'Publicando…' : 'Publicar'}
        </button>
      </div>
    </form>
  );
}
