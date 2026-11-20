import { http } from '../../api/http';
import { useEffect, useState, type FormEvent, type KeyboardEvent } from 'react';
import { useAutoDismiss } from '../../hooks/useAutoDismiss';
import { HomeIcon, ChevronDownIcon } from '../Icons';
import ForumRichEditor from './ForumRichEditor';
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

const MAX_TAGS = 8;
const MAX_LINKS = 5;
const ACCEPTED_FILES = '.pdf,.png,.jpg,.jpeg,.webp,.gif,.txt,.md,.csv,.doc,.docx,.xls,.xlsx,.ppt,.pptx,.odt,.ods,.odp,.zip';

/** Misma normalización que el backend: sin tildes, minúsculas, alfanumérico + guiones. */
export function tagSlug(value: string) {
  return value.trim().replace(/^#+/, '').normalize('NFD').replace(/\p{M}/gu, '')
    .toLowerCase().replace(/[^a-z0-9]+/g, '-').replace(/^-+|-+$/g, '');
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
  const [tagInput, setTagInput] = useState('');
  const [tagSuggestions, setTagSuggestions] = useState<TagOption[]>([]);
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
    http.get<ProfessorshipOption[]>(`/api/forums/subjects/${encodeURIComponent(preselectedSubjectCode)}/professorships`)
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
    http.get<{ id: number; name: string }[]>(`/api/forums/subjects/${encodeURIComponent(preselectedSubjectCode)}/topics`)
      .then(data => {
        if (!cancelled) {
          setTopicTags(data.map(t => ({ id: t.id, slug: tagSlug(t.name), display_name: t.name, usage_count: 0 })));
        }
      })
      .catch(() => {
        if (!cancelled) setTopicTags([]);
      });

    // Tags más usados de la materia
    http.get<TagOption[]>(`/api/forums/tags?subject_code=${encodeURIComponent(preselectedSubjectCode)}&limit=15`)
      .then(data => {
        if (!cancelled) setExistingTags(data);
      })
      .catch(() => {
        if (!cancelled) setExistingTags([]);
      });

    return () => {
      cancelled = true;
    };
  }, [preselectedSubjectCode]);

  // Autocompletado de tags globales mientras se escribe
  useEffect(() => {
    const slug = tagSlug(tagInput);
    if (!slug) {
      setTagSuggestions([]);
      return;
    }
    const controller = new AbortController();
    const timer = window.setTimeout(() => {
      http.get<TagOption[]>(`/api/forums/tags?q=${encodeURIComponent(slug)}&limit=6`, { signal: controller.signal })
        .then(setTagSuggestions)
        .catch(() => undefined);
    }, 200);
    return () => {
      window.clearTimeout(timer);
      controller.abort();
    };
  }, [tagInput]);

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

  const isTagSelected = (tag: string) => selectedTags.some(t => tagSlug(t) === tagSlug(tag));

  const addTag = (raw: string) => {
    const display = raw.trim().replace(/^#+/, '').trim();
    if (!tagSlug(display) || isTagSelected(display)) return;
    if (selectedTags.length >= MAX_TAGS) {
      setFormError(`Podés agregar hasta ${MAX_TAGS} etiquetas.`);
      return;
    }
    setSelectedTags(prev => [...prev, display]);
  };

  const removeTag = (tag: string) => {
    setSelectedTags(prev => prev.filter(t => tagSlug(t) !== tagSlug(tag)));
  };

  const toggleTag = (tag: string) => (isTagSelected(tag) ? removeTag(tag) : addTag(tag));

  const handleTagKeyDown = (e: KeyboardEvent<HTMLInputElement>) => {
    if (e.key === 'Enter' || e.key === ',' || (e.key === ' ' && tagInput.trim().startsWith('#'))) {
      e.preventDefault();
      addTag(tagInput);
      setTagInput('');
    } else if (e.key === 'Backspace' && !tagInput && selectedTags.length > 0) {
      removeTag(selectedTags[selectedTags.length - 1]);
    }
  };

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
        tags: tagInput.trim() && !isTagSelected(tagInput) ? [...selectedTags, tagInput.trim()] : selectedTags,
        links: links.map(l => l.trim()).filter(Boolean),
      };

      const createdPost = await http.post<{ id: number }>('/api/forums/posts', payload, {
        fallbackError: 'No pudimos publicar tu mensaje. Intentá nuevamente.',
      });

      for (const file of files) {
        const formData = new FormData();
        formData.append('file', file);
        await http.post(`/api/forums/posts/${createdPost.id}/files`, formData, {
          fallbackError: `Error al subir el archivo adjunto: ${file.name}`,
        });
      }

      setTitle('');
      setContent('');
      setSelectedTags([]);
      setTagInput('');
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
        <span className="field-label">
          Etiquetas <span className="opcional-tag">{selectedTags.length}/{MAX_TAGS}</span>
        </span>
        <div className="foros-tag-input" onClick={() => document.getElementById('foros-tag-input')?.focus()}>
          {selectedTags.map(tag => (
            <span key={tagSlug(tag)} className="foros-tag-chip foros-tag-chip--selected">
              #{tag}
              <button type="button" className="foros-tag-chip__remove" aria-label={`Quitar #${tag}`}
                onClick={() => removeTag(tag)}>
                <HomeIcon name="x" size={12} />
              </button>
            </span>
          ))}
          <input
            id="foros-tag-input"
            type="text"
            className="foros-tag-input__field"
            placeholder={selectedTags.length ? 'Agregar otra…' : 'Escribí un #tag y apretá Enter (ej. #parcial1, #valgrind)'}
            value={tagInput}
            maxLength={60}
            disabled={selectedTags.length >= MAX_TAGS}
            onChange={e => setTagInput(e.target.value)}
            onKeyDown={handleTagKeyDown}
            aria-label="Agregar etiqueta"
          />
        </div>
        {tagSuggestions.length > 0 && (
          <div className="foros-tag-chips" role="listbox" aria-label="Sugerencias de etiquetas">
            {tagSuggestions.filter(t => !isTagSelected(t.display_name)).map(tag => (
              <button key={tag.id} type="button" className="foros-tag-chip"
                onClick={() => { addTag(tag.display_name); setTagInput(''); }}>
                #{tag.display_name} <small>· {tag.usage_count}</small>
              </button>
            ))}
          </div>
        )}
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
              <span className="foros-tag-group-label">Populares en la materia</span>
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
      <div className="foros-field">
        <label htmlFor="question-form-body" className="field-label">
          Cuerpo de la publicación{!content.trim() && <span className="required-tag">Obligatorio</span>}
        </label>
        <ForumRichEditor
          id="question-form-body"
          placeholder="Explicá qué intentaste plantear, qué error tenés o qué querés compartir…"
          rows={6}
          maxLength={4000}
          value={content}
          ariaInvalid={descriptionTooLong || undefined}
          ariaDescribedBy={descriptionTooLong ? 'material-description-error' : undefined}
          onChange={next => {
            setContent(next);
            setFormError('');
          }}
        />
        <small>{content.length}/4000 caracteres<strong role="status">{content.length === 4000 ? ' · Llegaste al límite.' : ''}</strong></small>
        {descriptionTooLong && (
          <span id="material-description-error" className="inline-error-message" role="alert">
            La descripción no puede superar los 4000 caracteres.
          </span>
        )}
      </div>

      {/* Links (opcional) */}
      <div className="foros-field">
        <span className="field-label">
          Links{!links.some(l => l.trim()) && <span className="opcional-tag">Opcional</span>}
        </span>
        {links.map((link, idx) => (
          <div key={idx} className="foros-link-row">
            <input
              type="url"
              className="foros-input"
              placeholder="https://…"
              value={link}
              maxLength={500}
              onChange={e => setLinks(prev => prev.map((l, i) => (i === idx ? e.target.value : l)))}
            />
            {links.length > 1 && (
              <button type="button" className="foros-btn-remove" aria-label="Quitar link"
                onClick={() => setLinks(prev => prev.filter((_, i) => i !== idx))}>
                <HomeIcon name="x" size={14} />
              </button>
            )}
          </div>
        ))}
        {links.length < MAX_LINKS && (
          <button type="button" className="home-text-button" onClick={() => setLinks(prev => [...prev, ''])}>
            + Agregar otro link
          </button>
        )}
      </div>

      {/* Archivos adjuntos (opcional) */}
      <div className="foros-field">
        <span className="field-label">
          Archivos adjuntos{files.length === 0 && <span className="opcional-tag">Opcional</span>}
        </span>
        <p className="field-hint" style={{ fontSize: '0.825rem', color: 'var(--color-muted)', margin: '0 0 8px 0' }}>
          Imágenes, PDF, Office/OpenDocument, TXT, MD, CSV o ZIP (máx. 15 MB por archivo).
        </p>
        <div className="foros-file-dropzone">
          <input
            type="file"
            id="file-upload-question-form"
            multiple
            accept={ACCEPTED_FILES}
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
