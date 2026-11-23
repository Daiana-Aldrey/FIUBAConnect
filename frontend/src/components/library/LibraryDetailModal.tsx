import { useEffect, useRef, useState } from 'react';
import { Link } from 'react-router-dom';
import { http } from '../../api/http';
import {
  KIND_LABELS,
  MATERIAL_KIND_LABELS,
  libraryFileUrl,
  type LibraryItem,
} from '../../api/library';
import { useModalDialog } from '../../hooks/useModalDialog';
import ForumRichText from '../forum/ForumRichText';
import { LibraryIcon } from './LibraryIcons';
import {
  KIND_VISUAL,
  extractDomain,
  fileExtension,
  formatLibraryDate,
  formatLibrarySize,
  isImageFile,
  isPdfFile,
  isTextReadableFile,
} from './libraryDisplay';

interface CommunityPostFile {
  id: number;
  file_name: string;
  file_path: string;
  mime_type: string;
  size_bytes: number;
}

interface CommunityPostPreview {
  body: string;
  author?: { name: string };
  files?: CommunityPostFile[];
  links?: { id: number; url: string }[];
}

export default function LibraryDetailModal({
  item,
  onClose,
  onEdit,
  onDelete,
}: {
  item: LibraryItem;
  onClose: () => void;
  onEdit: () => void;
  onDelete: (item: LibraryItem) => Promise<void>;
}) {
  const closeButtonRef = useRef<HTMLButtonElement>(null);
  const dialog = useModalDialog(closeButtonRef);

  const isCommunity = item.origin === 'COMMUNITY';
  const hasOwnFile = !isCommunity && (item.kind === 'IMAGE' || item.kind === 'DOCUMENT');
  const ownIsPdf = hasOwnFile && item.kind === 'DOCUMENT' && isPdfFile(item.mime_type, item.file_name);
  const ownIsText = hasOwnFile && item.kind === 'DOCUMENT' && isTextReadableFile(item.mime_type, item.file_name);
  const ownIsImage = hasOwnFile && item.kind === 'IMAGE';

  const [textContent, setTextContent] = useState<string | null>(null);
  const [textLoading, setTextLoading] = useState(false);
  const [textError, setTextError] = useState(false);

  const [postPreview, setPostPreview] = useState<CommunityPostPreview | null>(null);
  const [postLoading, setPostLoading] = useState(false);
  const [activePostFileId, setActivePostFileId] = useState<number | null>(null);

  const [confirmDelete, setConfirmDelete] = useState(false);
  const [deleting, setDeleting] = useState(false);

  useEffect(() => {
    setConfirmDelete(false);
    setDeleting(false);
    setTextContent(null);
    setTextError(false);
    setPostPreview(null);
    setActivePostFileId(null);

    if (ownIsText) {
      let cancelled = false;
      setTextLoading(true);
      fetch(libraryFileUrl(item.id), { credentials: 'include' })
        .then(res => {
          if (!res.ok) throw new Error('Error al leer archivo');
          return res.text();
        })
        .then(content => {
          if (!cancelled) setTextContent(content);
        })
        .catch(() => {
          if (!cancelled) setTextError(true);
        })
        .finally(() => {
          if (!cancelled) setTextLoading(false);
        });
      return () => { cancelled = true; };
    }

    if (isCommunity && item.source_post) {
      let cancelled = false;
      setPostLoading(true);
      http.get<CommunityPostPreview>(`/api/forums/posts/${item.source_post.id}`)
        .then(post => {
          if (cancelled) return;
          setPostPreview(post);
          if (post.files && post.files.length > 0) {
            setActivePostFileId(post.files[0].id);
          }
        })
        .catch(() => {
          if (!cancelled) setPostPreview(null);
        })
        .finally(() => {
          if (!cancelled) setPostLoading(false);
        });
      return () => { cancelled = true; };
    }
  }, [item.id, ownIsText, isCommunity, item.source_post]);

  const visual = KIND_VISUAL[item.kind];
  const postFiles = postPreview?.files ?? [];
  const activePostFile = postFiles.find(f => f.id === activePostFileId) ?? postFiles[0] ?? null;
  const activePostFileUrl = activePostFile ? `/api/storage/${activePostFile.file_path}` : '';
  const hasWideViewer = ownIsPdf || ownIsImage || ownIsText || postFiles.length > 0;

  async function handleConfirmDelete() {
    if (deleting) return;
    setDeleting(true);
    try {
      await onDelete(item);
    } finally {
      setDeleting(false);
    }
  }

  return (
    <dialog
      ref={dialog}
      className={`lib-modal lib-modal--detail${hasWideViewer ? ' lib-modal--wide' : ''}`}
      aria-labelledby="lib-detail-title"
      onCancel={event => {
        event.preventDefault();
        if (!deleting) onClose();
      }}
      onClick={event => {
        if (event.target === dialog.current && !deleting) onClose();
      }}
    >
      <div className="lib-modal__shell">
        <header className="lib-modal__header">
          <div className="lib-detail__badges">
            <span className={`lib-badge ${visual.badgeClass}`}>
              <LibraryIcon name={visual.icon} size={13} />
              <span>{KIND_LABELS[item.kind]}</span>
            </span>
            {item.material_kind && (
              <span className="lib-badge lib-badge--neutral">
                {MATERIAL_KIND_LABELS[item.material_kind]}
              </span>
            )}
            <span className={`lib-badge ${isCommunity ? 'lib-badge--community' : 'lib-badge--origin'}`}>
              <LibraryIcon name={isCommunity ? 'users' : 'lock'} size={12} />
              <span>{isCommunity ? 'De la comunidad' : 'Mío (Privado)'}</span>
            </span>
          </div>

          <button
            ref={closeButtonRef}
            type="button"
            className="lib-modal__close"
            onClick={onClose}
            disabled={deleting}
            aria-label="Cerrar detalle"
          >
            <LibraryIcon name="x" size={18} />
          </button>
        </header>

        <div className="lib-modal__body lib-detail__body">
          <div className="lib-detail__head">
            {item.subject && (
              <p className="lib-detail__subject">
                {item.subject.name} · {item.subject.code}
              </p>
            )}
            <h2 id="lib-detail-title" className="lib-detail__title">{item.title}</h2>
            <p className="lib-detail__meta">
              Guardado el {formatLibraryDate(item.created_at)}
              {postPreview?.author?.name ? ` · Publicado por ${postPreview.author.name}` : ''}
              {item.size_bytes != null ? ` · ${formatLibrarySize(item.size_bytes)}` : ''}
            </p>
          </div>

          {/* 1. Imagen propia */}
          {ownIsImage && (
            <div className="lib-viewer">
              <FileActionBar
                fileName={item.file_name || 'Imagen'}
                sizeBytes={item.size_bytes}
                viewUrl={libraryFileUrl(item.id)}
                downloadUrl={libraryFileUrl(item.id, true)}
                downloadName={item.file_name || 'imagen.jpg'}
              />
              <div className="lib-viewer__image-stage">
                <img src={libraryFileUrl(item.id)} alt={item.title} />
              </div>
              {item.body && <div className="lib-detail__note">{item.body}</div>}
            </div>
          )}

          {/* 2. Documento propio (PDF, texto/markdown/csv o descargable) */}
          {hasOwnFile && item.kind === 'DOCUMENT' && (
            <div className="lib-viewer">
              <FileActionBar
                fileName={item.file_name || 'Documento'}
                sizeBytes={item.size_bytes}
                viewUrl={ownIsPdf || ownIsText ? libraryFileUrl(item.id) : undefined}
                downloadUrl={libraryFileUrl(item.id, true)}
                downloadName={item.file_name || 'documento'}
              />

              {ownIsPdf ? (
                <div className="lib-viewer__pdf-stage">
                  <iframe
                    src={`${libraryFileUrl(item.id)}#toolbar=1&navpanes=0`}
                    title={item.file_name || item.title}
                    className="lib-viewer__iframe"
                  />
                </div>
              ) : ownIsText ? (
                <div className="lib-viewer__text-stage">
                  {textLoading ? (
                    <p className="lib-viewer__status">Cargando documento…</p>
                  ) : textError ? (
                    <p className="lib-viewer__status">
                      No se pudo mostrar la vista previa del texto. Podés descargarlo con el botón de arriba.
                    </p>
                  ) : (
                    <pre className="lib-viewer__text">{textContent}</pre>
                  )}
                </div>
              ) : (
                <div className="lib-viewer__fallback">
                  <div className="lib-viewer__fallback-icon">
                    <LibraryIcon name="file-spreadsheet" size={26} />
                  </div>
                  <div className="lib-viewer__fallback-ext">
                    {fileExtension(item.file_name).toUpperCase() || 'ARCHIVO'}
                  </div>
                  <p className="lib-viewer__fallback-title">{item.file_name}</p>
                  <p className="lib-viewer__fallback-desc">
                    Este formato no admite vista previa integrada en el navegador. Podés descargarlo para abrirlo en tu equipo.
                  </p>
                  <a
                    href={libraryFileUrl(item.id, true)}
                    download={item.file_name || 'documento'}
                    className="lib-btn lib-btn--primary"
                  >
                    <LibraryIcon name="download" size={16} />
                    <span>Descargar archivo</span>
                  </a>
                </div>
              )}

              {item.body && (
                <div className="lib-detail__note">
                  <span className="lib-detail__note-label">Notas sobre el documento</span>
                  <p>{item.body}</p>
                </div>
              )}
            </div>
          )}

          {/* 3. Enlace */}
          {item.kind === 'LINK' && item.url && (
            <div className="lib-detail__section">
              <div className="lib-link-box">
                <div className="lib-link-box__icon">
                  <LibraryIcon name="globe" size={18} />
                </div>
                <div className="lib-link-box__info">
                  <strong>{extractDomain(item.url)}</strong>
                  <span>{item.url}</span>
                </div>
                <a
                  href={item.url}
                  target="_blank"
                  rel="noopener noreferrer"
                  className="lib-btn lib-btn--primary lib-btn--sm"
                >
                  <LibraryIcon name="external-link" size={14} />
                  <span>Abrir enlace</span>
                </a>
              </div>
              {item.body && <div className="lib-detail__note">{item.body}</div>}
            </div>
          )}

          {/* 4. Nota propia */}
          {!isCommunity && item.kind === 'NOTE' && (
            <div className="lib-detail__note">
              {item.body || 'Nota sin contenido adicional.'}
            </div>
          )}

          {/* 5. Material de la comunidad */}
          {isCommunity && (
            <div className="lib-detail__section">
              {item.source_post ? (
                <>
                  <div className="lib-community-banner">
                    <div>
                      <p className="lib-community-banner__eyebrow">Publicación original del foro</p>
                      <p className="lib-community-banner__title">
                        {item.source_post.subject_name
                          ? `${item.source_post.title} · ${item.source_post.subject_name}`
                          : item.source_post.title}
                      </p>
                    </div>
                    <Link to={`/foros/p/${item.source_post.id}`} className="lib-btn lib-btn--outline lib-btn--sm">
                      <LibraryIcon name="external-link" size={14} />
                      <span>Ver en el foro</span>
                    </Link>
                  </div>

                  {postLoading && (
                    <p className="lib-viewer__status">Cargando contenido de la publicación…</p>
                  )}

                  {postPreview?.body && (
                    <div className="lib-detail__note">
                      <ForumRichText content={postPreview.body} />
                    </div>
                  )}

                  {postFiles.length > 0 && activePostFile && (
                    <div className="lib-viewer">
                      {postFiles.length > 1 && (
                        <div className="lib-viewer__tabs" role="tablist" aria-label="Archivos adjuntos">
                          {postFiles.map(file => (
                            <button
                              key={file.id}
                              type="button"
                              role="tab"
                              aria-selected={file.id === activePostFile.id}
                              className={`lib-viewer__tab${file.id === activePostFile.id ? ' lib-viewer__tab--active' : ''}`}
                              onClick={() => setActivePostFileId(file.id)}
                            >
                              <LibraryIcon name="file-text" size={14} />
                              <span>{file.file_name}</span>
                            </button>
                          ))}
                        </div>
                      )}

                      <FileActionBar
                        fileName={activePostFile.file_name}
                        sizeBytes={activePostFile.size_bytes}
                        viewUrl={
                          isPdfFile(activePostFile.mime_type, activePostFile.file_name)
                          || isImageFile(activePostFile.mime_type, activePostFile.file_name)
                            ? activePostFileUrl
                            : undefined
                        }
                        downloadUrl={activePostFileUrl}
                        downloadName={activePostFile.file_name}
                      />

                      {isPdfFile(activePostFile.mime_type, activePostFile.file_name) ? (
                        <div className="lib-viewer__pdf-stage">
                          <iframe
                            src={`${activePostFileUrl}#toolbar=1&navpanes=0`}
                            title={activePostFile.file_name}
                            className="lib-viewer__iframe"
                          />
                        </div>
                      ) : isImageFile(activePostFile.mime_type, activePostFile.file_name) ? (
                        <div className="lib-viewer__image-stage">
                          <img src={activePostFileUrl} alt={activePostFile.file_name} />
                        </div>
                      ) : (
                        <div className="lib-viewer__fallback">
                          <div className="lib-viewer__fallback-icon">
                            <LibraryIcon name="file-spreadsheet" size={26} />
                          </div>
                          <p className="lib-viewer__fallback-title">{activePostFile.file_name}</p>
                          <a
                            href={activePostFileUrl}
                            download={activePostFile.file_name}
                            target="_blank"
                            rel="noopener noreferrer"
                            className="lib-btn lib-btn--primary"
                          >
                            <LibraryIcon name="download" size={16} />
                            <span>Descargar archivo</span>
                          </a>
                        </div>
                      )}
                    </div>
                  )}
                </>
              ) : (
                <div className="lib-community-gone">
                  El autor eliminó la publicación original{item.source_title ? ` (“${item.source_title}”)` : ''}.
                </div>
              )}
            </div>
          )}
        </div>

        <footer className="lib-modal__footer lib-modal__footer--split">
          {confirmDelete ? (
            <div className="lib-detail__confirm" role="alert">
              <span className="lib-detail__confirm-text">
                {isCommunity
                  ? '¿Quitar de tu biblioteca? La publicación sigue en el foro.'
                  : hasOwnFile
                    ? '¿Eliminar? También se borra el archivo subido.'
                    : '¿Eliminar este elemento? No se puede deshacer.'}
              </span>
              <div className="lib-detail__confirm-actions">
                <button
                  type="button"
                  className="lib-btn lib-btn--ghost lib-btn--sm"
                  disabled={deleting}
                  onClick={() => setConfirmDelete(false)}
                >
                  Cancelar
                </button>
                <button
                  type="button"
                  className="lib-btn lib-btn--danger lib-btn--sm"
                  disabled={deleting}
                  onClick={handleConfirmDelete}
                >
                  {deleting ? 'Eliminando…' : isCommunity ? 'Quitar' : 'Eliminar'}
                </button>
              </div>
            </div>
          ) : (
            <>
              <button
                type="button"
                className="lib-btn lib-btn--danger-ghost"
                onClick={() => setConfirmDelete(true)}
              >
                <LibraryIcon name="trash-2" size={15} />
                <span>{isCommunity ? 'Quitar de biblioteca' : 'Eliminar'}</span>
              </button>

              <div className="lib-modal__footer-right">
                <button type="button" className="lib-btn lib-btn--outline" onClick={onEdit}>
                  <LibraryIcon name="pencil" size={15} />
                  <span>Editar</span>
                </button>
                <button type="button" className="lib-btn lib-btn--primary" onClick={onClose}>
                  Cerrar
                </button>
              </div>
            </>
          )}
        </footer>
      </div>
    </dialog>
  );
}

function FileActionBar({
  fileName,
  sizeBytes,
  viewUrl,
  downloadUrl,
  downloadName,
}: {
  fileName: string;
  sizeBytes: number | null;
  viewUrl?: string;
  downloadUrl: string;
  downloadName: string;
}) {
  return (
    <div className="lib-viewer__bar">
      <div className="lib-viewer__file-info">
        <span className="lib-viewer__file-icon">
          <LibraryIcon name="file-check" size={16} />
        </span>
        <div className="lib-viewer__file-meta">
          <strong>{fileName}</strong>
          {sizeBytes != null && <span>{formatLibrarySize(sizeBytes)}</span>}
        </div>
      </div>

      <div className="lib-viewer__actions">
        {viewUrl && (
          <a
            href={viewUrl}
            target="_blank"
            rel="noopener noreferrer"
            className="lib-btn lib-btn--outline lib-btn--sm"
          >
            <LibraryIcon name="external-link" size={14} />
            <span>Abrir aparte</span>
          </a>
        )}
        <a
          href={downloadUrl}
          download={downloadName}
          className="lib-btn lib-btn--primary lib-btn--sm"
        >
          <LibraryIcon name="download" size={14} />
          <span>Descargar</span>
        </a>
      </div>
    </div>
  );
}
