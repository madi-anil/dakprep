import { useCallback, useEffect, useState } from 'react';
import { fetchHealth } from './api/client';
import { StatusBar, type AppTab } from './components/StatusBar';
import { StudentPracticeView } from './components/StudentPracticeView';
import { DevWorkbenchView } from './components/DevWorkbenchView';
import type { HealthResponse } from './types/api';
import './App.css';

export function App() {
  const [activeTab, setActiveTab] = useState<AppTab>('practice');
  const [health, setHealth] = useState<HealthResponse | null>(null);
  const [healthError, setHealthError] = useState<string | null>(null);
  const [healthLoading, setHealthLoading] = useState<boolean>(true);

  const loadHealth = useCallback(async (signal?: AbortSignal) => {
    setHealthLoading(true);
    setHealthError(null);
    try {
      const data = await fetchHealth(signal);
      setHealth(data);
    } catch (err) {
      if (err instanceof DOMException && err.name === 'AbortError') {
        return;
      }
      setHealth(null);
      setHealthError('Backend offline (start Spring Boot on :8080)');
    } finally {
      setHealthLoading(false);
    }
  }, []);

  useEffect(() => {
    const controller = new AbortController();
    void loadHealth(controller.signal);
    return () => controller.abort();
  }, [loadHealth]);

  return (
    <div className="app-shell">
      <StatusBar
        activeTab={activeTab}
        onTabChange={setActiveTab}
        health={health}
        healthError={healthError}
        healthLoading={healthLoading}
        onRefreshHealth={() => void loadHealth()}
      />

      <main className="app-main">
        {activeTab === 'practice' ? (
          <StudentPracticeView />
        ) : (
          <DevWorkbenchView />
        )}
      </main>

      <footer className="app-footer">
        DakPrep Phase 4A shell · Unofficial India Post LDCE study tool · Verified questions only on Student Practice
      </footer>
    </div>
  );
}

export default App;
