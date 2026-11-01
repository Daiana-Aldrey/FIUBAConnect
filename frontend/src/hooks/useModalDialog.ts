import { useEffect, useRef, type RefObject } from 'react';

/** Abre el dialog nativo y restaura el scroll del documento al desmontarse. */
export function useModalDialog(initialFocus?: RefObject<HTMLElement>) {
  const dialog = useRef<HTMLDialogElement>(null);
  useEffect(() => {
    const modal = dialog.current;
    const previousOverflow = document.body.style.overflow;
    modal?.showModal();
    initialFocus?.current?.focus();
    document.body.style.overflow = 'hidden';
    return () => { modal?.close(); document.body.style.overflow = previousOverflow; };
  }, [initialFocus]);
  return dialog;
}
