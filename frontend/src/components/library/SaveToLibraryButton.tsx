import { useEffect, useState } from 'react';
import { Link } from 'react-router-dom';
import { HomeIcon } from '../Icons';
import { getSavedPostStatus, removePostFromLibrary, savePostToLibrary } from '../../api/library';
import { useAutoDismiss } from '../../hooks/useAutoDismiss';
import '../../styles/library.css';

type LibraryToast = 'saved' | 'removed' | 'error' | null;

const LIBRARY_TOAST_DURATION = 4000;

export default function SaveToLibraryButton({ postId }: { postId: number }) {
  const [saved, setSaved] = useState<boolean | null>(null);
  const [busy, setBusy] = useState(false);
  const [toast, setToast] = useAutoDismiss<LibraryToast>(null, LIBRARY_TOAST_DURATION);

  useEffect(() => {
    let cancelled = false;
    setToast(null);
    getSavedPostStatus(postId)
      .then(status => { if (!cancelled) setSaved(status.saved); })
      .catch(() => { if (!cancelled) setSaved(false); });
    return () => { cancelled = true; };
  }, [postId, setToast]);

  async function toggle() {
    if (busy || saved === null) return;
    setBusy(true);
    setToast(null);
    try {
      if (saved) {
        await removePostFromLibrary(postId);
        setSaved(false);
        setToast('removed');
      } else {
        await savePostToLibrary(postId);
        setSaved(true);
        setToast('saved');
      }
    } catch {
      setToast('error');
    } finally {
      setBusy(false);
    }
  }

  return (
    <>
      <button type="button" className={`button${saved ? ' lib-save-button--on' : ''}`}
        aria-pressed={saved ?? false} disabled={busy || saved === null} onClick={toggle}>
        <HomeIcon name="bookmark" size={16} />
        <span>{saved ? 'Guardado en tu biblioteca' : 'Guardar en mi biblioteca'}</span>
      </button>
      {toast && (
        <div
          className={`toast-notification ${toast === 'error' ? 'toast-notification--error' : 'toast-notification--success'}`}
          role={toast === 'error' ? 'alert' : 'status'}
        >
          <span>
            {toast === 'saved' && (
              <>
                Guardado. <Link to="/biblioteca">Ver mi biblioteca</Link>
              </>
            )}
            {toast === 'removed' && 'Quitado de tu biblioteca.'}
            {toast === 'error' && 'No se pudo actualizar tu biblioteca.'}
          </span>
        </div>
      )}
    </>
  );
}
