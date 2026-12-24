import { lazy, Suspense, useEffect, useRef, useState } from 'react';
import { AppNav } from './components/AppNav';
import { HealthChip } from './components/HealthChip';
import { HomeView } from './components/HomeView';
import { PracticeView } from './components/PracticeView';
import { ProfileView } from './components/ProfileView';
import { useHashRoute } from './hooks/useHashRoute';
import './App.css';

// The checker tools are loaded only in development builds, so they never ship to students.
const DevWorkbenchView = import.meta.env.DEV
  ? lazy(() =>
      import('./components/DevWorkbenchView').then((m) => ({ default: m.DevWorkbenchView })),
    )
  : null;

const TITLES = {
  home: 'Today',
  practice: 'Practice',
  profile: 'Profile',
  dev: 'Dev Checker Workbench',
} as const;

export function App() {
  const [route] = useHashRoute();
  const [offline, setOffline] = useState(false);
  const mainRef = useRef<HTMLElement>(null);

  useEffect(() => {
    document.title = `${TITLES[route]} · DakPrep`;
    mainRef.current?.focus();
  }, [route]);

  return (
    <div className="app">
      <header className="app-header">
        <div className="brand">
          <span className="brand-mark" aria-hidden="true">
            D
          </span>
          <span className="brand-text">
            <strong>DakPrep</strong>
            <small>India Post LDCE practice</small>
          </span>
        </div>
        <AppNav route={route} showDev={import.meta.env.DEV} />
        <HealthChip onOfflineChange={setOffline} />
      </header>

      {offline && (
        <div className="offline-banner" role="alert">
          Can’t reach the server. Check your internet connection, then tap “Retry” at the top.
          {import.meta.env.DEV && ' (Developers: start Spring Boot on :8080.)'}
        </div>
      )}

      <main className="app-main" id="main" ref={mainRef} tabIndex={-1}>
        {route === 'home' && <HomeView />}
        {route === 'practice' && <PracticeView />}
        {route === 'profile' && <ProfileView />}
        {route === 'dev' && DevWorkbenchView && (
          <Suspense fallback={<p className="state-note">Loading…</p>}>
            <p className="dev-banner">DEV ONLY — checker tools. This screen is not part of the student app.</p>
            <DevWorkbenchView />
          </Suspense>
        )}
      </main>

      <footer className="app-footer">
        Free, independent study tool — not affiliated with the Department of Posts. Verify rules on
        indiapost.gov.in.
      </footer>
    </div>
  );
}

export default App;
