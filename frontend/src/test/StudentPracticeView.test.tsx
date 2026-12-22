import { render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { describe, expect, it, vi } from 'vitest';
import { StudentPracticeView } from '../components/StudentPracticeView';

function jsonResponse(body: unknown, status = 200): Response {
  return new Response(JSON.stringify(body), {
    status,
    headers: { 'Content-Type': 'application/json' },
  });
}

const SAMPLE_QUESTION_WITH_EXTRA_INTERNAL_FIELDS = {
  id: 42,
  tracks: ['MTS', 'POSTMAN_MG'],
  circle: null,
  language: 'en',
  difficultyLevel: 1,
  readingLevel: 'SIMPLE',
  stem: 'Who can nominate a person for a Post Office Savings Bank account?',
  correctOption: 'B',
  options: [
    { label: 'A', text: 'Only joint account holders', explanation: 'Single account holders may also nominate.' },
    { label: 'B', text: 'An adult depositor holding a single or joint account', explanation: 'Clause 12 allows nomination by adult depositors.' },
    { label: 'C', text: 'Only Branch Postmasters', explanation: 'Postmasters cannot nominate on behalf of depositors.' },
    { label: 'D', text: 'Nomination is prohibited', explanation: 'Nomination is expressly permitted under POSB rules.' },
  ],
  citation: {
    documentTitle: 'POSB CBS Manual, 2026 Part-I',
    clauseRef: '12. Nomination',
    pageNumber: 43,
    officialUrl: 'https://www.indiapost.gov.in/documents/guidelines',
  },
  // Simulated accidental leakage from server — client projection must drop these
  rawChunkText: 'SECRET_RAW_CHUNK_TEXT_MUST_NEVER_APPEAR',
  retrievedChunkIds: [46, 47],
  checker1Name: 'internal_checker_alice',
};

describe('StudentPracticeView', () => {
  it('shows clean empty state when 0 verified questions are returned and disables Telugu/Marathi', async () => {
    vi.stubGlobal(
      'fetch',
      vi.fn().mockResolvedValue(jsonResponse([])),
    );

    render(<StudentPracticeView />);

    expect(
      await screen.findByText(/No verified questions available yet/i),
    ).toBeInTheDocument();

    const languageSelect = screen.getByLabelText(/^Language$/i);
    const teluguOption = Array.from(languageSelect.querySelectorAll('option')).find(
      (opt) => opt.value === 'te',
    );
    const marathiOption = Array.from(languageSelect.querySelectorAll('option')).find(
      (opt) => opt.value === 'mr',
    );

    expect(teluguOption).toBeDisabled();
    expect(teluguOption).toHaveTextContent(/Unlocks after native review/i);
    expect(marathiOption).toBeDisabled();
    expect(marathiOption).toHaveTextContent(/Unlocks after native review/i);

    vi.unstubAllGlobals();
  });

  it('hides answer/explanations until an option is clicked, then reveals all 4 explanations and citation without leaking raw chunk fields', async () => {
    const user = userEvent.setup();
    vi.stubGlobal(
      'fetch',
      vi.fn().mockResolvedValue(jsonResponse([SAMPLE_QUESTION_WITH_EXTRA_INTERNAL_FIELDS])),
    );

    const { container } = render(<StudentPracticeView />);

    expect(
      await screen.findByText(SAMPLE_QUESTION_WITH_EXTRA_INTERNAL_FIELDS.stem),
    ).toBeInTheDocument();

    // Hidden before click
    expect(screen.queryByRole('region', { name: /Option explanations/i })).not.toBeInTheDocument();
    expect(screen.queryByRole('region', { name: /Official citation/i })).not.toBeInTheDocument();
    expect(screen.queryByText(/Clause 12 allows nomination/i)).not.toBeInTheDocument();

    // Raw chunk fields must never appear in DOM before or after selection
    expect(container.textContent).not.toContain('SECRET_RAW_CHUNK_TEXT_MUST_NEVER_APPEAR');
    expect(container.textContent).not.toContain('internal_checker_alice');

    // Click the wrong option (A)
    await user.click(screen.getByRole('button', { name: /Only joint account holders/i }));

    expect(screen.getByText(/Not quite — you selected Option A/i)).toBeInTheDocument();
    expect(screen.getByRole('region', { name: /Option explanations/i })).toBeInTheDocument();
    expect(screen.getByRole('region', { name: /Official citation/i })).toBeInTheDocument();

    // All 4 explanations visible
    for (const opt of SAMPLE_QUESTION_WITH_EXTRA_INTERNAL_FIELDS.options) {
      expect(screen.getByText(opt.explanation)).toBeInTheDocument();
    }

    // Citation rendered with link
    expect(screen.getByText(/POSB CBS Manual, 2026 Part-I/i)).toBeInTheDocument();
    expect(screen.getByText(/12\. Nomination/i)).toBeInTheDocument();
    expect(screen.getByText(/Page 43/i)).toBeInTheDocument();
    const link = screen.getByRole('link', { name: /Open official source/i });
    expect(link).toHaveAttribute('href', 'https://www.indiapost.gov.in/documents/guidelines');

    // Still zero leakage after click
    expect(container.textContent).not.toContain('SECRET_RAW_CHUNK_TEXT_MUST_NEVER_APPEAR');
    expect(container.textContent).not.toContain('internal_checker_alice');

    vi.unstubAllGlobals();
  });

  it('sends separate Difficulty Level and Reading Level query params when filtering', async () => {
    const user = userEvent.setup();
    const fetchMock = vi.fn().mockResolvedValue(jsonResponse([]));
    vi.stubGlobal('fetch', fetchMock);

    render(<StudentPracticeView />);
    await screen.findByText(/No verified questions available yet/i);

    await user.selectOptions(screen.getByLabelText(/Exam Track/i), 'MTS');
    await user.selectOptions(screen.getByLabelText(/^Language$/i), 'hi');
    await user.selectOptions(screen.getByLabelText(/Difficulty Level/i), '2');
    await user.selectOptions(screen.getByLabelText(/Reading Level/i), 'STANDARD');

    await waitFor(() => {
      const lastCallUrl = String(fetchMock.mock.calls.at(-1)?.[0]);
      expect(lastCallUrl).toContain('track=MTS');
      expect(lastCallUrl).toContain('language=hi');
      expect(lastCallUrl).toContain('difficultyLevel=2');
      expect(lastCallUrl).toContain('readingLevel=STANDARD');
    });

    vi.unstubAllGlobals();
  });

  it('submits a report to POST /api/questions/{id}/report and displays confirmation', async () => {
    const user = userEvent.setup();
    const fetchMock = vi.fn((url: string, init?: RequestInit) => {
      if (url.startsWith('/api/questions/practice')) {
        return Promise.resolve(jsonResponse([SAMPLE_QUESTION_WITH_EXTRA_INTERNAL_FIELDS]));
      }
      if (url === '/api/questions/42/report' && init?.method === 'POST') {
        return Promise.resolve(
          jsonResponse(
            {
              reportId: 7,
              questionId: 42,
              status: 'OPEN',
              createdAt: '2026-12-22T04:00:00Z',
            },
            201,
          ),
        );
      }
      return Promise.reject(new Error(`Unexpected fetch: ${url}`));
    });
    vi.stubGlobal('fetch', fetchMock);

    render(<StudentPracticeView />);
    await screen.findByText(SAMPLE_QUESTION_WITH_EXTRA_INTERNAL_FIELDS.stem);

    await user.click(screen.getByRole('button', { name: /Report this answer/i }));
    await user.type(screen.getByLabelText(/Your email/i), 'tester@example.com');
    await user.type(screen.getByLabelText(/What looks incorrect/i), 'Check SB Order 13/2026');
    await user.click(screen.getByRole('button', { name: /Submit report/i }));

    expect(await screen.findByText(/Report #7 submitted for Question #42 \(OPEN\)/i)).toBeInTheDocument();

    const reportCall = fetchMock.mock.calls.find(([url]) => url === '/api/questions/42/report');
    expect(reportCall).toBeDefined();
    expect(JSON.parse(String(reportCall?.[1]?.body))).toEqual({
      reporterEmail: 'tester@example.com',
      reason: 'Check SB Order 13/2026',
    });

    vi.unstubAllGlobals();
  });
});
