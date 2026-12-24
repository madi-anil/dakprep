import { render, screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { PracticeView } from '../components/PracticeView';
import { attemptStore, bookmarkStore } from '../lib/progress';
import { jsonResponse, makeQuestion, resetAppState, withServerOnlyFields } from './helpers';

beforeEach(resetAppState);

function mockQuestions(list: unknown[]) {
  const fetchMock = vi.fn().mockResolvedValue(jsonResponse(list));
  vi.stubGlobal('fetch', fetchMock);
  return fetchMock;
}

describe('PracticeView', () => {
  it('shows a clean empty state when no verified questions exist', async () => {
    mockQuestions([]);
    render(<PracticeView />);
    expect(await screen.findByText(/No verified questions available yet/i)).toBeInTheDocument();
  });

  it('groups questions by document and clause, and keeps difficulty and reading level separate', async () => {
    mockQuestions([
      makeQuestion({ id: 1 }),
      makeQuestion({ id: 2 }),
      makeQuestion({ id: 3, citation: { ...makeQuestion().citation, clauseRef: 'Chapter 9 — Closure', pageNumber: 90 } }),
    ]);
    render(<PracticeView />);

    expect(await screen.findByRole('heading', { name: 'POSB CBS Manual 2026 Part-I' })).toBeInTheDocument();
    const rows = screen.getAllByRole('button', { name: /Chapter/ });
    expect(rows).toHaveLength(2);
    expect(rows[0]).toHaveTextContent('Chapter 4 — Opening accounts');
    expect(rows[0]).toHaveTextContent('2 questions');
    expect(rows[1]).toHaveTextContent('1 question');

    expect(screen.getByLabelText('Difficulty Level (1–3)')).toBeInTheDocument();
    expect(screen.getByLabelText(/Only questions with my reading level/i)).toBeInTheDocument();

    const language = screen.getByLabelText('Language');
    expect(within(language).getByRole('option', { name: /Telugu.*Unlocks after native review/ })).toBeDisabled();
    expect(within(language).getByRole('option', { name: /Marathi.*Unlocks after native review/ })).toBeDisabled();
  });

  it('hides the answer until an option is chosen, then reveals explanations and citation with no raw chunk data', async () => {
    const user = userEvent.setup();
    mockQuestions([withServerOnlyFields(makeQuestion())]);
    render(<PracticeView />);

    await user.click(await screen.findByRole('button', { name: /Practise all 1 question/ }));

    expect(screen.getByText(makeQuestion().stem)).toBeInTheDocument();
    expect(screen.queryByText('Why B is right')).not.toBeInTheDocument();
    expect(screen.queryByText('Official Citation')).not.toBeInTheDocument();

    await user.click(screen.getByRole('button', { name: /Option C text/ }));

    expect(screen.getByText(/Not quite — you chose Option C/)).toBeInTheDocument();
    for (const why of ['Why A is wrong', 'Why B is right', 'Why C is wrong', 'Why D is wrong']) {
      expect(screen.getByText(why)).toBeInTheDocument();
    }
    expect(screen.getByText('POSB CBS Manual 2026 Part-I')).toBeInTheDocument();
    expect(screen.getByText('Page 42')).toBeInTheDocument();
    expect(screen.getByRole('link', { name: 'Open official source' })).toHaveAttribute(
      'href',
      'https://www.indiapost.gov.in/example.pdf',
    );

    expect(document.body.textContent).not.toContain('SECRET_RAW_CHUNK_TEXT');
    expect(document.body.textContent).not.toContain('Ravi');
  });

  it('records only the first answer and feeds the mistake notebook', async () => {
    const user = userEvent.setup();
    mockQuestions([makeQuestion()]);
    render(<PracticeView />);

    await user.click(await screen.findByRole('button', { name: /Practise all 1 question/ }));
    await user.click(screen.getByRole('button', { name: /Option C text/ }));
    await user.click(screen.getByRole('button', { name: /Option B text/ })); // ignored

    const attempts = attemptStore.get();
    expect(attempts).toHaveLength(1);
    expect(attempts[0]).toMatchObject({ questionId: 1, selected: 'C', correct: false });

    await user.click(screen.getByRole('button', { name: 'See results' }));
    expect(screen.getByText('0 of 1 correct')).toBeInTheDocument();
    await user.click(screen.getByRole('button', { name: 'Back to sections' }));
    expect(screen.getByRole('button', { name: /Mistake notebook/ })).toBeEnabled();
  });

  it('saves a question for later', async () => {
    const user = userEvent.setup();
    mockQuestions([makeQuestion()]);
    render(<PracticeView />);
    await user.click(await screen.findByRole('button', { name: /Practise all 1 question/ }));
    await user.click(screen.getByRole('button', { name: 'Save for later' }));
    expect(bookmarkStore.get()).toEqual([1]);
    expect(screen.getByRole('button', { name: /Saved/ })).toHaveAttribute('aria-pressed', 'true');
  });

  it('submits a report for the question', async () => {
    const user = userEvent.setup();
    const fetchMock = vi
      .fn()
      .mockResolvedValueOnce(jsonResponse([makeQuestion()]))
      .mockResolvedValueOnce(
        jsonResponse({ reportId: 5, questionId: 1, status: 'OPEN', createdAt: '2026-12-22T10:00:00Z' }, 201),
      );
    vi.stubGlobal('fetch', fetchMock);
    render(<PracticeView />);

    await user.click(await screen.findByRole('button', { name: /Practise all 1 question/ }));
    await user.click(screen.getByRole('button', { name: 'Report this answer' }));
    await user.type(screen.getByLabelText(/email/i), 'tester@example.com');
    await user.type(screen.getByLabelText(/what looks incorrect or outdated/i), 'Rate looks outdated');
    await user.click(screen.getByRole('button', { name: /submit report/i }));

    const [url, init] = fetchMock.mock.calls[1];
    expect(url).toBe('/api/questions/1/report');
    expect(JSON.parse((init as RequestInit).body as string)).toEqual({
      reporterEmail: 'tester@example.com',
      reason: 'Rate looks outdated',
    });
  });

  it('shows a retry when questions cannot be loaded', async () => {
    vi.stubGlobal('fetch', vi.fn().mockRejectedValue(new TypeError('Failed to fetch')));
    render(<PracticeView />);
    expect(await screen.findByRole('alert')).toHaveTextContent(/Can’t load questions/);
    expect(screen.getByRole('button', { name: 'Try again' })).toBeInTheDocument();
  });
});
