import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { describe, expect, it, vi } from 'vitest';
import { StatusBar } from '../components/StatusBar';

describe('StatusBar', () => {
  it('renders backend, Postgres, pgvector, and AI provider when healthy', () => {
    render(
      <StatusBar
        activeTab="practice"
        onTabChange={vi.fn()}
        health={{
          status: 'UP',
          database: { status: 'UP', name: 'postprep' },
          pgvector: { status: 'UP', version: '1.0.0' },
          aiProvider: 'gemini',
        }}
        healthError={null}
        healthLoading={false}
        onRefreshHealth={vi.fn()}
      />,
    );

    expect(screen.getByText(/Backend: UP/i)).toBeInTheDocument();
    expect(screen.getByText(/Postgres: UP \(postprep\)/i)).toBeInTheDocument();
    expect(screen.getByText(/pgvector: UP v1\.0\.0/i)).toBeInTheDocument();
    expect(screen.getByText(/AI: gemini/i)).toBeInTheDocument();
    expect(screen.getByRole('tab', { name: /Student Practice/i })).toBeInTheDocument();
    expect(screen.getByRole('tab', { name: /Dev Checker Workbench/i })).toBeInTheDocument();
    expect(screen.getByText('DEV ONLY')).toBeInTheDocument();
  });

  it('shows offline banner when backend is unreachable and switches tabs', async () => {
    const user = userEvent.setup();
    const onTabChange = vi.fn();
    const onRefreshHealth = vi.fn();

    render(
      <StatusBar
        activeTab="practice"
        onTabChange={onTabChange}
        health={null}
        healthError="Backend offline (start Spring Boot on :8080)"
        healthLoading={false}
        onRefreshHealth={onRefreshHealth}
      />,
    );

    expect(
      screen.getByRole('alert'),
    ).toHaveTextContent('Backend offline (start Spring Boot on :8080)');

    await user.click(screen.getByRole('button', { name: /Retry/i }));
    expect(onRefreshHealth).toHaveBeenCalledTimes(1);

    await user.click(screen.getByRole('tab', { name: /Dev Checker Workbench/i }));
    expect(onTabChange).toHaveBeenCalledWith('workbench');
  });
});
