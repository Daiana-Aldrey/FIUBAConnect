import { useCallback, useEffect, useRef, useState, type Dispatch, type SetStateAction } from 'react';

export const DEFAULT_TOAST_DURATION = 4000;
export const SUCCESS_TOAST_DURATION = 4000;

export function useAutoDismiss<T>(
  initialValue: T,
  duration: number = DEFAULT_TOAST_DURATION,
): [T, Dispatch<SetStateAction<T>>] {
  const [value, setValue] = useState<T>(initialValue);
  const [trigger, setTrigger] = useState(0);
  const initialValueRef = useRef(initialValue);
  initialValueRef.current = initialValue;

  const setWithReset: Dispatch<SetStateAction<T>> = useCallback((action) => {
    setValue(action);
    setTrigger((prev) => prev + 1);
  }, []);

  useEffect(() => {
    if (!value) return;
    const timer = window.setTimeout(() => {
      setValue(initialValueRef.current);
    }, duration);
    return () => window.clearTimeout(timer);
  }, [value, trigger, duration]);

  return [value, setWithReset];
}
