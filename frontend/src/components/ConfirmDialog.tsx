import { useRef } from 'react';
import { useModalDialog } from '../hooks/useModalDialog';
import '../features/reviews/review-form.css';

interface ConfirmDialogProps {
  title: string;
  message: string;
  confirmLabel: string;
  onConfirm: () => void;
  onCancel: () => void;
}

export default function ConfirmDialog({ title, message, confirmLabel, onConfirm, onCancel }: ConfirmDialogProps) {
  const cancelButton = useRef<HTMLButtonElement>(null);
  const dialog = useModalDialog(cancelButton);

  return (
    <dialog ref={dialog} className="review-dialog confirm-dialog"
            aria-labelledby="confirm-dialog-title"
            onCancel={event => { event.preventDefault(); onCancel(); }}>
      <header className="review-dialog-heading">
        <div>
          <h2 id="confirm-dialog-title">{title}</h2>
          <p>{message}</p>
        </div>
      </header>
      <footer className="review-compose-footer">
        <div className="review-compose-actions">
          <button ref={cancelButton} className="btn btn--secondary" type="button" onClick={onCancel}>Cancelar</button>
          <button className="btn btn--primary" type="button" onClick={onConfirm}>{confirmLabel}</button>
        </div>
      </footer>
    </dialog>
  );
}
