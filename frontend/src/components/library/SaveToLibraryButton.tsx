import { useEffect, useState } from 'react';
import { Link } from 'react-router-dom';
import { HomeIcon } from '../Icons';
import { getSavedPostStatus, removePostFromLibrary, savePostToLibrary } from '../../api/library';
import '../../styles/library.css';

export default function SaveToLibraryButton({ postId }: { postId: number }) {
  const [saved, setSaved] = useState<boolean | null>(null);
  const [busy, setBusy] = useState(false);
  const [message, setMessage] = useState('');

  useEffect(() => {
    let cancelled = false;
    getSavedPostStatus(postId)
      .then(status => { if (!cancelled) setSaved(status.saved); })
      .catch(() => { if (!cancelled) setSaved(false); });
    return () => { cancelled = true; };
  }, [postId]);

  async function toggle() {
    if (busy || saved === null) return;
    setBusy(true);
    setMessage('');
    try {
      if (saved) {
        await removePostFromLibrary(postId);
        setSaved(false);
        setMessage('Quitado de tu biblioteca.');
      } else {
        await savePostToLibrary(postId);
        setSaved(true);
        setMessage('saved');
      }
    } catch {
      setMessage('No se pudo actualizar tu biblioteca.');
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
      {message && (
        <span className="inline-success-message" role="status">
          {message === 'saved' ? <>Guardado. <Link to="/biblioteca">Ver mi biblioteca</Link></> : message}
        </span>
      )}
    </>
  );
}
