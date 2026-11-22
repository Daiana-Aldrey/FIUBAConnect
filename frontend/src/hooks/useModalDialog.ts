import { useEffect, useRef, type RefObject } from 'react';

/** Abre el dialog nativo y restaura el scroll del documento al desmontarse. */
export function useModalDialog(initialFocus?: RefObject<HTMLElement>) {
  const dialog = useRef<HTMLDialogElement>(null);
  useEffect(() => {
    const modal = dialog.current;
    const root = document.documentElement;
    const previousOverflow = root.style.overflow;
    root.style.overflow = 'hidden';
    modal?.showModal();
    initialFocus?.current?.focus({ preventScroll: true });
    return () => {
      modal?.close();
      root.style.overflow = previousOverflow;
    };
  }, [initialFocus]);
  return dialog;
}
