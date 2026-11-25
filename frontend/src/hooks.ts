import { useCallback, useEffect, useState } from 'react';

export type Load<T> =
  | { state: 'loading' }
  | { state: 'error'; message: string }
  | { state: 'ready'; data: T };

/** Runs an async loader whenever its key changes. Returns the current state and a reload function. */
export function useLoad<T>(loader: () => Promise<T>, key: string): [Load<T>, () => void] {
  const [load, setLoad] = useState<Load<T>>({ state: 'loading' });
  const [attempt, setAttempt] = useState(0);

  useEffect(() => {
    let cancelled = false;
    setLoad({ state: 'loading' });
    loader().then(
      (data) => {
        if (!cancelled) setLoad({ state: 'ready', data });
      },
      (error: unknown) => {
        if (!cancelled) {
          setLoad({ state: 'error', message: error instanceof Error ? error.message : 'Unknown error' });
        }
      },
    );
    return () => {
      cancelled = true;
    };
    // The loader is recreated every render; the key says when it really changes.
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [key, attempt]);

  const reload = useCallback(() => setAttempt((n) => n + 1), []);
  return [load, reload];
}
