import { useCallback, useEffect, useState } from 'react';
import { fetchHealth } from '../api/client';
import type { HealthResponse } from '../types/api';

type State =
  | { kind: 'loading' }
  | { kind: 'offline' }
  | { kind: 'ready'; health: HealthResponse };

interface HealthChipProps {
  /** Shown to the student only when the server cannot be reached. */
  onOfflineChange?: (offline: boolean) => void;
}

export function HealthChip({ onOfflineChange }: HealthChipProps) {
  const [state, setState] = useState<State>({ kind: 'loading' });

  const check = useCallback(async () => {
    setState({ kind: 'loading' });
    try {
      const health = await fetchHealth();
      setState({ kind: 'ready', health });
    } catch {
      setState({ kind: 'offline' });
    }
  }, []);

  useEffect(() => {
    void check();
  }, [check]);

  useEffect(() => {
    onOfflineChange?.(state.kind === 'offline');
  }, [state.kind, onOfflineChange]);

  if (state.kind === 'loading') {
    return <span className="health-chip health-loading">Connecting…</span>;
  }
  if (state.kind === 'offline') {
    return (
      <button type="button" className="health-chip health-offline" onClick={() => void check()}>
        Server offline · Retry
      </button>
    );
  }
  const up = state.health.status === 'UP';
  const detail = `Postgres ${state.health.database.status} · pgvector ${
    state.health.pgvector.version ?? state.health.pgvector.status
  } · AI ${state.health.aiProvider}`;
  return (
    <span
      className={`health-chip ${up ? 'health-up' : 'health-down'}`}
      title={detail}
      data-testid="health-chip"
    >
      {up ? 'Connected' : 'Server degraded'}
      {import.meta.env.DEV && <span className="health-detail"> · {detail}</span>}
    </span>
  );
}
