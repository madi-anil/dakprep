import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import App from '../App';
import { jsonResponse, resetAppState } from './helpers';

beforeEach(resetAppState);

const HEALTH = {
  status: 'UP',
  database: { status: 'UP', name: 'postprep' },
  pgvector: { status: 'UP', version: '1.0.0' },
  aiProvider: 'gemini',
};

function routeFetch(health: () => Promise<Response>) {
  vi.stubGlobal(
    'fetch',
    vi.fn((url: string) => (url.includes('/api/health') ? health() : Promise.resolve(jsonResponse([])))),
  );
}

describe('App shell', () => {
  it('navigates between Home, Practice and Profile and marks the current page', async () => {
    routeFetch(() => Promise.resolve(jsonResponse(HEALTH)));
    const user = userEvent.setup();
    render(<App />);

    expect(screen.getByRole('link', { name: 'Home' })).toHaveAttribute('aria-current', 'page');
    await user.click(screen.getByRole('link', { name: 'Profile' }));
    expect(await screen.findByRole('heading', { name: 'Profile' })).toBeInTheDocument();
    expect(screen.getByRole('link', { name: 'Profile' })).toHaveAttribute('aria-current', 'page');
    await user.click(screen.getByRole('link', { name: 'Practice' }));
    expect(await screen.findByText(/No verified questions available yet/i)).toBeInTheDocument();
  });

  it('tells a student plainly when the server cannot be reached', async () => {
    routeFetch(() => Promise.reject(new TypeError('Failed to fetch')));
    render(<App />);
    expect(await screen.findByText(/Can’t reach the server/)).toBeInTheDocument();
    expect(screen.getByRole('button', { name: /Server offline · Retry/ })).toBeInTheDocument();
  });

  it('shows the connected state when the backend is healthy', async () => {
    routeFetch(() => Promise.resolve(jsonResponse(HEALTH)));
    render(<App />);
    expect(await screen.findByTestId('health-chip')).toHaveTextContent('Connected');
  });
});
