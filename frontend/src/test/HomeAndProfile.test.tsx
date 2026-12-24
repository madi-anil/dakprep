import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { HomeView } from '../components/HomeView';
import { ProfileView } from '../components/ProfileView';
import { profileStore } from '../lib/profile';
import { attemptStore, bookmarkStore, type Attempt } from '../lib/progress';
import { jsonResponse, makeQuestion, resetAppState } from './helpers';

beforeEach(() => {
  resetAppState();
  vi.stubGlobal('fetch', vi.fn().mockResolvedValue(jsonResponse([makeQuestion()])));
});

function attempt(over: Partial<Attempt> = {}): Attempt {
  return {
    questionId: 1,
    selected: 'C',
    correct: false,
    at: new Date().toISOString(),
    difficulty: 1,
    documentTitle: 'POSB CBS Manual 2026 Part-I',
    clauseRef: 'Chapter 4 — Opening accounts',
    ...over,
  };
}

describe('HomeView', () => {
  it('asks a new student to choose their exams', async () => {
    render(<HomeView />);
    expect(screen.getByRole('heading', { name: 'Set up your exams' })).toBeInTheDocument();
    expect(await screen.findByText(/1 verified question available/)).toBeInTheDocument();
  });

  it('shows today’s goal, streak and weak sections from local progress', async () => {
    profileStore.set((p) => ({ ...p, tracks: ['MTS'], dailyGoal: 5 }));
    attemptStore.set([attempt(), attempt(), attempt({ questionId: 2 })]);
    render(<HomeView />);

    expect(screen.queryByRole('heading', { name: 'Set up your exams' })).not.toBeInTheDocument();
    expect(screen.getByText('3 / 5')).toBeInTheDocument();
    expect(screen.getByText('2 more questions to reach today’s goal.')).toBeInTheDocument();
    expect(screen.getByRole('progressbar', { name: 'Questions answered today' })).toHaveAttribute('aria-valuenow', '3');
    expect(screen.getByText('1', { selector: '.stat-value' })).toBeInTheDocument(); // streak
    expect(screen.getByRole('heading', { name: 'Needs attention' })).toBeInTheDocument();
    expect(screen.getByText('Chapter 4 — Opening accounts')).toBeInTheDocument();
  });

  it('does not invent a percentage before five answers', () => {
    attemptStore.set([attempt()]);
    render(<HomeView />);
    expect(screen.getByText('accuracy after 5 answers')).toBeInTheDocument();
  });
});

describe('ProfileView', () => {
  it('saves any combination of exams and the circle on this device', async () => {
    const user = userEvent.setup();
    render(<ProfileView />);

    await user.click(screen.getByLabelText('MTS'));
    await user.click(screen.getByLabelText('PA / SA'));
    await user.type(screen.getByLabelText('Your Postal Circle'), 'Maharashtra');

    expect(profileStore.get().tracks).toEqual(['MTS', 'PA_SA']);
    expect(profileStore.get().circle).toBe('Maharashtra');
    expect(JSON.parse(window.localStorage.getItem('dakprep.profile.v1')!).tracks).toEqual(['MTS', 'PA_SA']);
  });

  it('keeps Telugu and Marathi locked and stores reading level and goal', async () => {
    const user = userEvent.setup();
    render(<ProfileView />);

    expect(screen.getByRole('option', { name: /Telugu.*Unlocks after native review/ })).toBeDisabled();
    expect(screen.getByRole('option', { name: /Marathi.*Unlocks after native review/ })).toBeDisabled();

    await user.click(screen.getByLabelText(/Simple/));
    await user.click(screen.getByRole('button', { name: '20' }));
    expect(profileStore.get().readingLevel).toBe('SIMPLE');
    expect(profileStore.get().dailyGoal).toBe(20);
  });

  it('repairs corrupted stored data instead of crashing', () => {
    window.localStorage.setItem(
      'dakprep.profile.v1',
      JSON.stringify({ tracks: ['MTS', 'HACKED'], dailyGoal: 9999, language: 'xx', examDate: 'tomorrow' }),
    );
    profileStore.reset();
    window.localStorage.setItem(
      'dakprep.profile.v1',
      JSON.stringify({ tracks: ['MTS', 'HACKED'], dailyGoal: 9999, language: 'xx', examDate: 'tomorrow' }),
    );
    // Force a fresh read from storage through the storage event path.
    window.dispatchEvent(new StorageEvent('storage', { key: 'dakprep.profile.v1' }));
    expect(profileStore.get()).toMatchObject({ tracks: ['MTS'], dailyGoal: 10, language: 'en', examDate: '' });
  });

  it('deletes profile, progress and saved questions only after confirmation', async () => {
    const user = userEvent.setup();
    profileStore.set((p) => ({ ...p, tracks: ['MTS'] }));
    attemptStore.set([attempt()]);
    bookmarkStore.set([1]);
    render(<ProfileView />);

    await user.click(screen.getByRole('button', { name: 'Delete my data on this device' }));
    expect(attemptStore.get()).toHaveLength(1); // nothing deleted yet
    await user.click(screen.getByRole('button', { name: 'Yes, delete' }));

    expect(attemptStore.get()).toEqual([]);
    expect(bookmarkStore.get()).toEqual([]);
    expect(profileStore.get().tracks).toEqual([]);
    expect(screen.getByText('Your data on this device was deleted.')).toBeInTheDocument();
  });
});
