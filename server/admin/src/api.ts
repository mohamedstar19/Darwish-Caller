import { useCallback, useEffect, useState } from 'react';

export class RequestError extends Error {
  readonly status: number;
  constructor(status: number, message: string) {
    super(message);
    this.status = status;
  }
}

export async function api<T>(path: string, init: { method?: string; body?: object; signal?: AbortSignal } = {}): Promise<T> {
  let response: Response;
  try {
    response = await fetch(`/admin/api${path}`, {
      method: init.method ?? 'GET',
      signal: init.signal,
      ...(init.body && { body: JSON.stringify(init.body), headers: { 'Content-Type': 'application/json' } }),
    });
  } catch (error) {
    if (init.signal?.aborted) throw error;
    throw new RequestError(0, 'مش عارفين نوصل للسيرفر. اتأكد من النت وجرّب تاني.');
  }
  const data = response.status === 204 ? null : await response.json().catch(() => null);
  if (!response.ok) {
    if (response.status === 401 && path !== '/login') window.dispatchEvent(new Event('signed-out'));
    throw new RequestError(response.status, data?.message ?? 'حصلت مشكلة. جرّب تاني.');
  }
  return data as T;
}

/** Loads `path`, keeping the previous data on screen until the new data arrives. */
export function useApi<T>(path: string) {
  const [data, setData] = useState<T>();
  const [error, setError] = useState<string>();
  const [version, setVersion] = useState(0);
  useEffect(() => {
    const abort = new AbortController();
    api<T>(path, { signal: abort.signal }).then(
      (result) => { setData(result); setError(undefined); },
      (e: Error) => { if (!abort.signal.aborted) setError(e.message); },
    );
    return () => abort.abort();
  }, [path, version]);
  const reload = useCallback(() => setVersion((v) => v + 1), []);
  return { data, error, setError, reload };
}
