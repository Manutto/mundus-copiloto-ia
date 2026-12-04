import { useEffect, useState } from 'react';
import { api, type Project } from '../api';
import type { RcaJob, SavedRca, RcaExtraction } from '../types/rca';

export const isRcaTaskActive = (state: string) => ['EN_COLA', 'EN_PROCESO'].includes(state);
function savedJob() {
  try {
    const value = Number(sessionStorage.getItem('rca-task'));
    return Number.isSafeInteger(value) && value > 0 ? value : null;
  } catch {
    return null;
  }
}

export function useRcaExtraction(selected: Record<string, Project>) {
  const [task, setTask] = useState<number | null>(savedJob);
  const [job, setJob] = useState<RcaJob | null>(null);
  const [error, setError] = useState('');
  const [starting, setStarting] = useState(false);
  const [saved, setSaved] = useState<SavedRca[]>([]);
  const [detail, setDetail] = useState<RcaExtraction | null>(null);
  const [opening, setOpening] = useState(false);
  useEffect(() => {
    const c = new AbortController();
    api<SavedRca[]>('/api/datos/rca', { signal: c.signal })
      .then(setSaved)
      .catch(() => {});
    return () => c.abort();
  }, []);
  useEffect(() => {
    if (!task) return;
    const c = new AbortController();
    let timer: ReturnType<typeof setTimeout> | undefined;
    async function poll() {
      try {
        const result = await api<RcaJob>(`/api/datos/tareas/${task}`, { signal: c.signal });
        setJob(result);
        setError('');
        if (isRcaTaskActive(result.estado)) timer = setTimeout(() => void poll(), 3000);
        else setSaved(await api<SavedRca[]>('/api/datos/rca', { signal: c.signal }));
      } catch (e) {
        if (!c.signal.aborted) {
          setError((e as Error).message);
          timer = setTimeout(() => void poll(), 10000);
        }
      }
    }
    void poll();
    return () => {
      c.abort();
      clearTimeout(timer);
    };
  }, [task]);
  async function start() {
    setStarting(true);
    setError('');
    try {
      const result = await api<{ tarea_id: number }>('/api/datos/rca/lotes', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ expedientes: Object.keys(selected) }),
      });
      setJob(null);
      setTask(result.tarea_id);
      try {
        sessionStorage.setItem('rca-task', String(result.tarea_id));
      } catch {
        /* La tarea permanece en el servidor. */
      }
    } catch (e) {
      setError((e as Error).message);
    } finally {
      setStarting(false);
    }
  }
  async function open(id: number) {
    setOpening(true);
    setError('');
    try {
      setDetail(await api<RcaExtraction>(`/api/datos/rca/extracciones/${id}`));
    } catch (e) {
      setError((e as Error).message);
    } finally {
      setOpening(false);
    }
  }

  return {
    task,
    job,
    error,
    starting,
    saved,
    detail,
    opening,
    start,
    open,
    close: () => setDetail(null),
  };
}
