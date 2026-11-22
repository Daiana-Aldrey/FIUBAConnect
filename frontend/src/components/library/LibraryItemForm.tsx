import { useEffect, useRef, useState, type DragEvent, type FormEvent } from 'react';
import SubjectSelect, { type SubjectOption } from '../SubjectSelect';
import { useModalDialog } from '../../hooks/useModalDialog';
import {
  KIND_LABELS,
  MATERIAL_KIND_LABELS,
  LibraryApiError,
  createLibraryItem,
  updateLibraryItem,
  uploadLibraryFile,
  type FieldErrors,
  type LibraryItem,
  type LibraryItemKind,
  type MaterialKind,
} from '../../api/library';
import { LibraryIcon } from './LibraryIcons';
import { KIND_VISUAL, extractDomain, formatLibrarySize } from './libraryDisplay';

const NEW_KINDS: LibraryItemKind[] = ['NOTE', 'LINK', 'IMAGE', 'DOCUMENT'];

const ACCEPT: Record<'IMAGE' | 'DOCUMENT', string> = {
  IMAGE: 'image/jpeg,image/png,image/webp,image/gif',
  DOCUMENT: '.pdf,.doc,.docx,.ppt,.pptx,.xls,.xlsx,.odt,.ods,.odp,.txt,.md,.csv,.zip',
};

const MAX_FILE_BYTES = 15 * 1024 * 1024;

export default function LibraryItemForm({
  item,
  initialKind = 'NOTE',
  initialMaterialKind = '',
  subjects,
  onClose,
  onSaved,
}: {
  item: LibraryItem | null;
  initialKind?: LibraryItemKind;
  initialMaterialKind?: MaterialKind | '';
  subjects: SubjectOption[];
  onClose: () => void;
  onSaved: (item: LibraryItem, created: boolean) => void;
}) {
  const titleInput = useRef<HTMLInputElement>(null);
  const fileInput = useRef<HTMLInputElement>(null);
  const noteInput = useRef<HTMLTextAreaElement>(null);
  const dialog = useModalDialog(titleInput);

  const editing = item !== null;
  const isCommunity = item?.origin === 'COMMUNITY';

  const [kind, setKind] = useState<LibraryItemKind>(item?.kind ?? initialKind);
  const [title, setTitle] = useState(item?.title ?? '');
  const [body, setBody] = useState(item?.body ?? '');
  const [url, setUrl] = useState(item?.url ?? '');
  const [file, setFile] = useState<File | null>(null);
  const [imagePreviewUrl, setImagePreviewUrl] = useState<string | null>(null);
  const [dragging, setDragging] = useState(false);
  const [subjectCode, setSubjectCode] = useState(item?.subject?.code ?? '');
  const [materialKind, setMaterialKind] = useState<MaterialKind | ''>(
    item?.material_kind ?? (editing ? '' : initialMaterialKind),
  );
  const [errors, setErrors] = useState<FieldErrors>({});
  const [formError, setFormError] = useState('');
  const [saving, setSaving] = useState(false);

  const needsFile = !editing && (kind === 'IMAGE' || kind === 'DOCUMENT');

  useEffect(() => {
    if (!file || kind !== 'IMAGE') {
      setImagePreviewUrl(null);
      return;
    }
    const objectUrl = URL.createObjectURL(file);
    setImagePreviewUrl(objectUrl);
    return () => URL.revokeObjectURL(objectUrl);
  }, [file, kind]);

  function chooseFile(selected: File | null) {
    setErrors(prev => ({ ...prev, file: undefined }));
    if (selected && selected.size > MAX_FILE_BYTES) {
      setFile(null);
      setErrors(prev => ({ ...prev, file: 'El archivo supera los 15 MB.' }));
      return;
    }
    setFile(selected);
  }

  function handleDrop(event: DragEvent<HTMLDivElement>) {
    event.preventDefault();
    setDragging(false);
    if (saving) return;
    const dropped = event.dataTransfer.files?.[0] ?? null;
    if (dropped) chooseFile(dropped);
  }

  function insertNoteSnippet(snippet: string) {
    setBody(prev => (prev && !prev.endsWith('\n') ? `${prev}\n${snippet}` : `${prev}${snippet}`));
    noteInput.current?.focus();
  }

  function validate(): FieldErrors {
    const found: FieldErrors = {};
    if (!title.trim() && !needsFile) found.title = 'Poné un título para encontrarlo después.';
    if (isCommunity) return found;
    if (kind === 'NOTE' && !body.trim()) found.body = 'La nota está vacía. Escribí algo antes de guardar.';
    if (kind === 'LINK' && !url.trim()) found.url = 'Pegá el enlace que querés guardar.';
    if (needsFile && !file) found.file = 'Elegí un archivo para subir.';
    return found;
  }

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (saving) return;
    const found = validate();
    setErrors(found);
    setFormError('');
    if (Object.keys(found).length > 0) return;

    const input = { title: title.trim(), body, url, subject_code: subjectCode, material_kind: materialKind };
    setSaving(true);
    try {
      let saved: LibraryItem;
      if (editing) saved = await updateLibraryItem(item.id, input);
      else if (needsFile && file) saved = await uploadLibraryFile(file, input);
      else saved = await createLibraryItem(kind as 'NOTE' | 'LINK', input);
      onSaved(saved, !editing);
    } catch (error) {
      if (error instanceof LibraryApiError) {
        setErrors(error.fields);
        setFormError(Object.keys(error.fields).length ? '' : error.message);
      } else {
        setFormError('No se pudo conectar. Intentá nuevamente.');
      }
    } finally {
      setSaving(false);
    }
  }

  const normalizedUrl = url.trim() ? (url.trim().startsWith('http') ? url.trim() : `https://${url.trim()}`) : '';

  return (
    <dialog
      ref={dialog}
      className="lib-modal"
      aria-labelledby="lib-form-title"
      onCancel={event => {
        event.preventDefault();
        if (!saving) onClose();
      }}
      onClick={event => {
        if (event.target === dialog.current && !saving) onClose();
      }}
    >
      <div className="lib-modal__shell">
        <header className="lib-modal__header">
          <div>
            <span className="lib-modal__eyebrow">Mi biblioteca</span>
            <h2 id="lib-form-title" className="lib-modal__title">
              {editing ? 'Editar material' : 'Agregar material'}
            </h2>
          </div>
          <button
            type="button"
            className="lib-modal__close"
            disabled={saving}
            onClick={onClose}
            aria-label="Cerrar modal"
          >
            <LibraryIcon name="x" size={18} />
          </button>
        </header>

        <form className="lib-modal__form" onSubmit={submit} noValidate>
          <div className="lib-modal__body">
            {!editing && (
              <fieldset className="lib-modal__fieldset">
                <legend className="lib-modal__section-label">1. Tipo de material</legend>
                <div className="lib-type-grid">
                  {NEW_KINDS.map(option => {
                    const active = kind === option;
                    return (
                      <button
                        key={option}
                        type="button"
                        aria-pressed={active}
                        disabled={saving}
                        className={`lib-type-btn${active ? ' lib-type-btn--active' : ''}`}
                        onClick={() => {
                          setKind(option);
                          setFile(null);
                          setErrors({});
                          setFormError('');
                        }}
                      >
                        <LibraryIcon name={KIND_VISUAL[option].icon} size={20} />
                        <span>{KIND_LABELS[option]}</span>
                      </button>
                    );
                  })}
                </div>
              </fieldset>
            )}

            <div className="lib-modal__field">
              <label htmlFor="lib-form-title-input" className="lib-modal__label field-label">
                <span>Título del material</span>
                {needsFile
                  ? !title.trim() && <span className="opcional-tag">Opcional</span>
                  : !title.trim() && <span className="required-tag">Obligatorio</span>}
              </label>
              <input
                ref={titleInput}
                id="lib-form-title-input"
                type="text"
                maxLength={200}
                value={title}
                disabled={saving}
                placeholder="Ej. Teorema de Stokes — Condiciones y ejemplos"
                className="lib-input"
                onChange={event => setTitle(event.target.value)}
              />
              {needsFile && (
                <small className="lib-hint">Si lo dejás vacío se usa el nombre del archivo</small>
              )}
              {errors.title && <span className="inline-error-message" role="alert">{errors.title}</span>}
            </div>

            {isCommunity ? (
              <div className="lib-modal__field">
                <span className="lib-modal__label field-label">Publicación original</span>
                <p className="lib-readonly">
                  {item.source_post
                    ? `${item.source_post.title} · No se modifica al editar tu copia`
                    : 'El autor eliminó la publicación original'}
                </p>
              </div>
            ) : (
              <>
                {kind === 'NOTE' && (
                  <div className="lib-modal__field">
                    <div className="lib-modal__label-row">
                      <label htmlFor="lib-form-note" className="lib-modal__label field-label">
                        <span>Contenido de la nota</span>
                        {!body.trim() && <span className="required-tag">Obligatorio</span>}
                      </label>
                      <div className="lib-snippet-bar">
                        <button type="button" disabled={saving} onClick={() => insertNoteSnippet('## Idea clave\n')}>
                          + Título
                        </button>
                        <button type="button" disabled={saving} onClick={() => insertNoteSnippet('• Punto importante:\n')}>
                          + Lista
                        </button>
                      </div>
                    </div>
                    <textarea
                      ref={noteInput}
                      id="lib-form-note"
                      rows={5}
                      maxLength={4000}
                      value={body}
                      disabled={saving}
                      placeholder="Escribí acá tus apuntes, definiciones, código o pasos de resolución..."
                      className="lib-textarea"
                      onChange={event => setBody(event.target.value)}
                    />
                    <div className="lib-modal__hint-row">
                      <small className="lib-hint">{body.length}/4000 caracteres</small>
                    </div>
                    {errors.body && <span className="inline-error-message" role="alert">{errors.body}</span>}
                  </div>
                )}

                {kind === 'LINK' && (
                  <div className="lib-modal__field">
                    <label htmlFor="lib-form-url" className="lib-modal__label field-label">
                      <span>URL del recurso</span>
                      {!url.trim() && <span className="required-tag">Obligatorio</span>}
                    </label>
                    <div className="lib-input-icon-wrap">
                      <LibraryIcon name="globe" size={16} className="lib-input-icon" />
                      <input
                        id="lib-form-url"
                        type="url"
                        maxLength={500}
                        value={url}
                        disabled={saving}
                        inputMode="url"
                        placeholder="https://campus.fi.uba.ar/..."
                        className="lib-input lib-input--with-icon"
                        onChange={event => setUrl(event.target.value)}
                      />
                    </div>
                    <div className="lib-link-preview">
                      <div className="lib-link-preview__icon">
                        <LibraryIcon name="external-link" size={16} />
                      </div>
                      <div className="lib-link-preview__text">
                        <strong>{normalizedUrl ? extractDomain(normalizedUrl) : 'Vista previa del enlace'}</strong>
                        <span>
                          {normalizedUrl || 'Pegá una dirección web para generar la tarjeta de acceso rápido'}
                        </span>
                      </div>
                    </div>
                    {errors.url && <span className="inline-error-message" role="alert">{errors.url}</span>}

                    <label htmlFor="lib-form-link-desc" className="lib-modal__label field-label lib-mt-sm">
                      <span>Descripción breve</span>
                      {!body.trim() && <span className="opcional-tag">Opcional</span>}
                    </label>
                    <input
                      id="lib-form-link-desc"
                      type="text"
                      maxLength={4000}
                      value={body}
                      disabled={saving}
                      placeholder="Ej. Lista de reproducción con ejercicios de parcial"
                      className="lib-input lib-input--sm"
                      onChange={event => setBody(event.target.value)}
                    />
                    {errors.body && <span className="inline-error-message" role="alert">{errors.body}</span>}
                  </div>
                )}

                {(kind === 'IMAGE' || kind === 'DOCUMENT') && (
                  <div className="lib-modal__field">
                    {needsFile ? (
                      <>
                        <span className="lib-modal__label field-label">
                          <span>{kind === 'IMAGE' ? 'Archivo de imagen' : 'Archivo adjunto'}</span>
                          {!file && <span className="required-tag">Obligatorio</span>}
                        </span>
                        <div
                          className={`lib-dropzone${dragging ? ' lib-dropzone--dragging' : ''}${file ? ' lib-dropzone--selected' : ''}`}
                          onDragOver={event => {
                            event.preventDefault();
                            if (!saving) setDragging(true);
                          }}
                          onDragLeave={() => setDragging(false)}
                          onDrop={handleDrop}
                        >
                          <input
                            ref={fileInput}
                            type="file"
                            accept={ACCEPT[kind]}
                            className="lib-dropzone__input"
                            disabled={saving}
                            onChange={event => chooseFile(event.target.files?.[0] ?? null)}
                          />

                          {imagePreviewUrl ? (
                            <div className="lib-dropzone__thumb">
                              <img src={imagePreviewUrl} alt="Vista previa" />
                            </div>
                          ) : (
                            <div className={`lib-dropzone__icon ${kind === 'IMAGE' ? 'lib-dropzone__icon--image' : 'lib-dropzone__icon--doc'}`}>
                              <LibraryIcon name={kind === 'IMAGE' ? 'image-plus' : 'file-up'} size={20} />
                            </div>
                          )}

                          <p className="lib-dropzone__title">
                            {file
                              ? `${file.name} (${formatLibrarySize(file.size)})`
                              : kind === 'IMAGE'
                                ? 'Arrastrá una captura o diagrama del pizarrón'
                                : 'Subí tu apunte, guía o resumen'}
                          </p>
                          <p className="lib-dropzone__sub">
                            {kind === 'IMAGE'
                              ? 'JPG, PNG, WEBP o GIF · máx. 15 MB'
                              : 'PDF, Word, PowerPoint, Excel, TXT, MD, CSV o ZIP · máx. 15 MB'}
                          </p>
                          <button
                            type="button"
                            className="lib-btn lib-btn--outline lib-btn--sm"
                            disabled={saving}
                            onClick={() => fileInput.current?.click()}
                          >
                            {file
                              ? 'Cambiar archivo'
                              : kind === 'IMAGE'
                                ? 'Elegir archivo'
                                : 'Seleccionar documento'}
                          </button>
                        </div>
                        {errors.file && <span className="inline-error-message" role="alert">{errors.file}</span>}
                      </>
                    ) : (
                      item?.file_name && (
                        <div className="lib-readonly-file">
                          <LibraryIcon name="file-check" size={16} />
                          <span>
                            Archivo adjunto: <strong>{item.file_name}</strong>
                            {item.size_bytes != null ? ` (${formatLibrarySize(item.size_bytes)})` : ''}
                          </span>
                        </div>
                      )
                    )}

                    <label htmlFor="lib-form-file-desc" className="lib-modal__label field-label lib-mt-sm">
                      <span>{kind === 'IMAGE' ? 'Descripción o referencia del diagrama' : 'Notas sobre el documento'}</span>
                      {!body.trim() && <span className="opcional-tag">Opcional</span>}
                    </label>
                    <input
                      id="lib-form-file-desc"
                      type="text"
                      maxLength={4000}
                      value={body}
                      disabled={saving}
                      placeholder={
                        kind === 'IMAGE'
                          ? 'Ej. Esquema de la clase práctica del martes'
                          : 'Ej. Incluye ejercicios 1 al 12 resueltos'
                      }
                      className="lib-input lib-input--sm"
                      onChange={event => setBody(event.target.value)}
                    />
                    {errors.body && <span className="inline-error-message" role="alert">{errors.body}</span>}
                  </div>
                )}
              </>
            )}

            <div className="lib-modal__grid-2">
              <div className="lib-modal__field">
                <label className="lib-modal__label field-label" htmlFor="lib-form-subject">
                  <span>Materia</span>
                  {!subjectCode && <span className="opcional-tag">Opcional</span>}
                </label>
                <SubjectSelect
                  id="lib-form-subject"
                  value={subjectCode}
                  subjects={subjects}
                  placeholder="Sin materia"
                  disabled={saving}
                  onChange={setSubjectCode}
                />
                {errors.subject_code && (
                  <span className="inline-error-message" role="alert">{errors.subject_code}</span>
                )}
              </div>

              <div className="lib-modal__field">
                <label className="lib-modal__label field-label" htmlFor="lib-form-class">
                  <span>Clasificación</span>
                  {!materialKind && <span className="opcional-tag">Opcional</span>}
                </label>
                <div className="lib-select-wrap">
                  <select
                    id="lib-form-class"
                    value={materialKind}
                    disabled={saving}
                    className="lib-select"
                    onChange={event => setMaterialKind(event.target.value as MaterialKind | '')}
                  >
                    <option value="">Sin clasificación</option>
                    {(Object.keys(MATERIAL_KIND_LABELS) as MaterialKind[]).map(value => (
                      <option key={value} value={value}>{MATERIAL_KIND_LABELS[value]}</option>
                    ))}
                  </select>
                  <LibraryIcon name="chevron-down" size={16} className="lib-select-chevron" />
                </div>
                {errors.material_kind && (
                  <span className="inline-error-message" role="alert">{errors.material_kind}</span>
                )}
              </div>
            </div>

            <div className="lib-privacy-box">
              <div className="lib-privacy-box__icon">
                <LibraryIcon name={isCommunity ? 'users' : 'lock'} size={16} />
              </div>
              <div>
                <p className="lib-privacy-box__title">
                  {isCommunity
                    ? 'Guardado desde la comunidad (Copia personal)'
                    : 'Privado en Mi biblioteca (Mío)'}
                </p>
                <p className="lib-privacy-box__desc">
                  {isCommunity
                    ? 'Tu título, materia y clasificación son personales y no alteran la publicación original.'
                    : 'Solo vos podés ver y editar este material.'}
                </p>
              </div>
            </div>

            {formError && (
              <p className="inline-error-message" role="alert">{formError}</p>
            )}
          </div>

          <footer className="lib-modal__footer">
            <button
              type="button"
              className="lib-btn lib-btn--outline"
              disabled={saving}
              onClick={onClose}
            >
              Cancelar
            </button>
            <button type="submit" className="lib-btn lib-btn--primary" disabled={saving}>
              <LibraryIcon name="check" size={16} />
              <span>
                {saving
                  ? 'Guardando…'
                  : editing
                    ? 'Guardar cambios'
                    : 'Guardar en mi biblioteca'}
              </span>
            </button>
          </footer>
        </form>
      </div>
    </dialog>
  );
}
