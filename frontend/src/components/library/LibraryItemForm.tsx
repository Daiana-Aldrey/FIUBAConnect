import { useRef, useState, type FormEvent } from 'react';
import SubjectSelect, { type SubjectOption } from '../SubjectSelect';
import LibraryKindIcon from './LibraryKindIcon';
import { useModalDialog } from '../../hooks/useModalDialog';
import {
  KIND_LABELS, MATERIAL_KIND_LABELS, LibraryApiError, createLibraryItem, updateLibraryItem, uploadLibraryFile,
  type FieldErrors, type LibraryItem, type LibraryItemKind, type MaterialKind,
} from '../../api/library';

const NEW_KINDS: LibraryItemKind[] = ['NOTE', 'LINK', 'IMAGE', 'DOCUMENT'];

const ACCEPT: Record<'IMAGE' | 'DOCUMENT', string> = {
  IMAGE: 'image/jpeg,image/png,image/webp',
  DOCUMENT: '.pdf,.doc,.docx,.ppt,.pptx,.xls,.xlsx,.txt,.zip',
};
const MAX_FILE_BYTES = 15 * 1024 * 1024;

export default function LibraryItemForm({ item, subjects, onClose, onSaved }: {
  item: LibraryItem | null;
  subjects: SubjectOption[];
  onClose: () => void;
  onSaved: (item: LibraryItem, created: boolean) => void;
}) {
  const titleInput = useRef<HTMLInputElement>(null);
  const dialog = useModalDialog(titleInput);
  const editing = item !== null;
  const isCommunity = item?.origin === 'COMMUNITY';

  const [kind, setKind] = useState<LibraryItemKind>(item?.kind ?? 'NOTE');
  const [title, setTitle] = useState(item?.title ?? '');
  const [body, setBody] = useState(item?.body ?? '');
  const [url, setUrl] = useState(item?.url ?? '');
  const [file, setFile] = useState<File | null>(null);
  const [subjectCode, setSubjectCode] = useState(item?.subject?.code ?? '');
  const [materialKind, setMaterialKind] = useState<MaterialKind | ''>(item?.material_kind ?? '');
  const [errors, setErrors] = useState<FieldErrors>({});
  const [formError, setFormError] = useState('');
  const [saving, setSaving] = useState(false);

  const needsFile = !editing && (kind === 'IMAGE' || kind === 'DOCUMENT');

  function chooseFile(selected: File | null) {
    setErrors(prev => ({ ...prev, file: undefined }));
    if (selected && selected.size > MAX_FILE_BYTES) {
      setFile(null);
      setErrors(prev => ({ ...prev, file: 'El archivo supera los 15 MB.' }));
      return;
    }
    setFile(selected);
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

  return (
    <dialog ref={dialog} className="lib-dialog" aria-labelledby="lib-form-title"
      onCancel={event => { event.preventDefault(); if (!saving) onClose(); }}>
      <h2 id="lib-form-title">{editing ? 'Editar elemento' : 'Agregar a mi biblioteca'}</h2>
      <form className="lib-form" onSubmit={submit} noValidate>
        {!editing && (
          <fieldset className="lib-field">
            <legend className="field-label">Tipo</legend>
            <div className="lib-kind-picker">
              {NEW_KINDS.map(option => (
                <button key={option} type="button" aria-pressed={kind === option} disabled={saving}
                  onClick={() => { setKind(option); setFile(null); setErrors({}); }}>
                  <LibraryKindIcon kind={option} size={22} />
                  {KIND_LABELS[option]}
                </button>
              ))}
            </div>
          </fieldset>
        )}

        {needsFile && (
          <label className="lib-field">
            <span className="field-label">Archivo</span>
            <input type="file" className="foros-input" accept={ACCEPT[kind as 'IMAGE' | 'DOCUMENT']} disabled={saving}
              onChange={event => chooseFile(event.target.files?.[0] ?? null)} />
            <small className="lib-hint">
              {kind === 'IMAGE' ? 'JPG, PNG o WEBP' : 'PDF, Word, PowerPoint, Excel, TXT o ZIP'} · máx. 15 MB
            </small>
            {errors.file && <span className="inline-error-message" role="alert">{errors.file}</span>}
          </label>
        )}

        <label className="lib-field">
          <span className="field-label">
            Título {needsFile && <span className="opcional-tag">Si lo dejás vacío se usa el nombre del archivo</span>}
          </span>
          <input ref={titleInput} className="foros-input" maxLength={200} value={title} disabled={saving}
            placeholder="Ej: Fórmulas para el final de Física II"
            onChange={event => setTitle(event.target.value)} />
          {errors.title && <span className="inline-error-message" role="alert">{errors.title}</span>}
        </label>

        {kind === 'LINK' && !isCommunity && (
          <label className="lib-field">
            <span className="field-label">Enlace</span>
            <input className="foros-input" maxLength={500} value={url} disabled={saving} placeholder="https://"
              inputMode="url" onChange={event => setUrl(event.target.value)} />
            {errors.url && <span className="inline-error-message" role="alert">{errors.url}</span>}
          </label>
        )}

        {isCommunity ? (
          <div className="lib-field">
            <span className="field-label">Publicación original</span>
            <p className="lib-readonly">
              {item.source_post
                ? `${item.source_post.title} · No se modifica al editar tu copia`
                : 'El autor eliminó la publicación original'}
            </p>
          </div>
        ) : (
          <label className="lib-field">
            <span className="field-label">
              {kind === 'NOTE' ? 'Contenido' : 'Descripción'} {kind !== 'NOTE' && <span className="opcional-tag">Opcional</span>}
            </span>
            <textarea className="foros-textarea" maxLength={4000} value={body} disabled={saving}
              placeholder={kind === 'NOTE' ? 'Escribí tu nota…' : ''}
              onChange={event => setBody(event.target.value)} />
            <small className="lib-hint">{body.length}/4000 caracteres</small>
            {errors.body && <span className="inline-error-message" role="alert">{errors.body}</span>}
          </label>
        )}

        <div className="lib-field">
          <label className="field-label" htmlFor="lib-form-subject">
            Materia <span className="opcional-tag">Opcional</span>
          </label>
          <SubjectSelect id="lib-form-subject" value={subjectCode} subjects={subjects}
            placeholder="Sin materia" disabled={saving} onChange={setSubjectCode} />
          {errors.subject_code && <span className="inline-error-message" role="alert">{errors.subject_code}</span>}
        </div>

        <fieldset className="lib-field">
          <legend className="field-label">Clasificación <span className="opcional-tag">Opcional</span></legend>
          <div className="lib-chips">
            {(Object.keys(MATERIAL_KIND_LABELS) as MaterialKind[]).map(value => (
              <button key={value} type="button" className="lib-chip lib-chip--tag" disabled={saving}
                aria-pressed={materialKind === value}
                onClick={() => setMaterialKind(materialKind === value ? '' : value)}>
                {MATERIAL_KIND_LABELS[value]}
              </button>
            ))}
          </div>
        </fieldset>

        {formError && <p className="inline-error-message" role="alert">{formError}</p>}

        <div className="foros-form-actions">
          <button type="button" className="lib-btn" disabled={saving} onClick={onClose}>Cancelar</button>
          <button type="submit" className="lib-btn lib-btn--primary" disabled={saving}>
            {saving ? 'Guardando…' : 'Guardar'}
          </button>
        </div>
      </form>
    </dialog>
  );
}
