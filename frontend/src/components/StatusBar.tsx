import type { HealthResponse } from '../types/api';
import './StatusBar.css';

export type AppTab = 'practice' | 'workbench';

interface StatusBarProps {
  activeTab: AppTab;
  onTabChange: (tab: AppTab) => void;
  health: HealthResponse | null;
  healthError: string | null;
  healthLoading: boolean;
  onRefreshHealth: () => void;
}

function statusBadgeClass(status: string | undefined): string {
  if (status === 'UP') {
    return 'badge badge-success';
  }
  return 'badge badge-danger';
}

export function StatusBar({
  activeTab,
  onTabChange,
  health,
  healthError,
  healthLoading,
  onRefreshHealth,
}: StatusBarProps) {
  return (
    <header className="status-header">
      <div className="status-header-inner">
        <div className="status-top-row">
          <div className="brand-group">
            <h1 className="brand-title">DakPrep</h1>
            <span className="brand-subtitle">India Post LDCE</span>
          </div>

          <div className="health-strip" aria-label="System health status">
            {healthLoading && !health && !healthError && (
              <span className="badge badge-neutral">Checking backend…</span>
            )}

            {health && (
              <>
                <span className={statusBadgeClass(health.status)}>
                  <span className="status-dot" aria-hidden="true" />
                  Backend: {health.status}
                </span>
                <span className={statusBadgeClass(health.database.status)}>
                  Postgres: {health.database.status}
                  {health.database.name ? ` (${health.database.name})` : ''}
                </span>
                <span className={statusBadgeClass(health.pgvector.status)}>
                  pgvector: {health.pgvector.status}
                  {health.pgvector.version ? ` v${health.pgvector.version}` : ''}
                </span>
                <span className="badge badge-indigo">
                  AI: {health.aiProvider}
                </span>
              </>
            )}

            {healthError && !health && (
              <span className="badge badge-warning">
                <span className="status-dot" aria-hidden="true" />
                Backend: Offline
              </span>
            )}

            <button
              type="button"
              className="btn btn-ghost btn-sm"
              onClick={onRefreshHealth}
              disabled={healthLoading}
              aria-label="Refresh backend status"
            >
              {healthLoading ? 'Checking…' : 'Refresh'}
            </button>
          </div>
        </div>

        {healthError && !health && (
          <div className="alert alert-warning offline-banner" role="alert">
            <span>{healthError}</span>
            <button
              type="button"
              className="btn btn-secondary btn-sm"
              onClick={onRefreshHealth}
              disabled={healthLoading}
            >
              Retry
            </button>
          </div>
        )}

        <nav className="tab-nav" role="tablist" aria-label="Workspace views">
          <button
            type="button"
            role="tab"
            id="tab-practice"
            aria-selected={activeTab === 'practice'}
            aria-controls="panel-practice"
            className={`tab-btn${activeTab === 'practice' ? ' active' : ''}`}
            onClick={() => onTabChange('practice')}
          >
            Student Practice
          </button>
          <button
            type="button"
            role="tab"
            id="tab-workbench"
            aria-selected={activeTab === 'workbench'}
            aria-controls="panel-workbench"
            className={`tab-btn${activeTab === 'workbench' ? ' active' : ''}`}
            onClick={() => onTabChange('workbench')}
          >
            Dev Checker Workbench
            <span className="badge badge-warning">DEV ONLY</span>
          </button>
        </nav>
      </div>
    </header>
  );
}
