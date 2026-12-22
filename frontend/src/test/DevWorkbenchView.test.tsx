import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { describe, expect, it, vi } from 'vitest';
import { DevWorkbenchView } from '../components/DevWorkbenchView';

function jsonResponse(body: unknown, status = 200): Response {
  return new Response(JSON.stringify(body), {
    status,
    headers: { 'Content-Type': 'application/json' },
  });
}

describe('DevWorkbenchView', () => {
  it('generates a grounded draft using enum language and renders preview', async () => {
    const user = userEvent.setup();
    const fetchMock = vi.fn().mockResolvedValue(
      jsonResponse(
        {
          questionId: 9,
          ruleId: null,
          status: 'DRAFT',
          tracks: ['MTS', 'POSTMAN_MG'],
          circle: null,
          language: 'en',
          difficultyLevel: 1,
          readingLevel: 'SIMPLE',
          stem: 'Sample grounded draft question stem?',
          options: [
            { label: 'A', text: 'Opt A', isCorrect: false, explanation: 'Exp A' },
            { label: 'B', text: 'Opt B', isCorrect: true, explanation: 'Exp B' },
            { label: 'C', text: 'Opt C', isCorrect: false, explanation: 'Exp C' },
            { label: 'D', text: 'Opt D', isCorrect: false, explanation: 'Exp D' },
          ],
          citationDoc: 'POSB CBS Manual, 2026 Part-I',
          citationClause: '12. Nomination',
          citationPage: 43,
          citationUrl: 'https://www.indiapost.gov.in/documents/guidelines',
          retrievedChunkIds: [46, 47],
          modelProvider: 'gemini',
          promptVersion: 'v1.1-grounded-mcq',
        },
        201,
      ),
    );
    vi.stubGlobal('fetch', fetchMock);

    render(<DevWorkbenchView />);

    await user.type(screen.getByLabelText(/^Topic$/i), 'Nomination rules');
    await user.click(screen.getByRole('button', { name: /Generate Grounded Draft/i }));

    expect(await screen.findByText(/Generated Draft #9/i)).toBeInTheDocument();
    expect(screen.getByText(/Sample grounded draft question stem\?/i)).toBeInTheDocument();
    expect(screen.getByText(/chunkIds=\[46, 47\]/i)).toBeInTheDocument();

    const [, init] = fetchMock.mock.calls[0] as [string, RequestInit];
    expect(JSON.parse(String(init.body))).toMatchObject({
      topic: 'Nomination rules',
      language: 'EN',
      difficultyLevel: 1,
      readingLevel: 'SIMPLE',
      tracks: ['MTS', 'POSTMAN_MG'],
    });

    vi.unstubAllGlobals();
  });

  it('renders CSV import counts and validation errors array on 200 response', async () => {
    const user = userEvent.setup();
    vi.stubGlobal(
      'fetch',
      vi.fn().mockResolvedValue(
        jsonResponse({
          totalRows: 3,
          verifiedCount: 1,
          rejectedCount: 1,
          draftCount: 1,
          errors: [
            'Row 3: missing checker_2_quoted_clause',
            'Row 4: invalid rejected_option_letters token X',
          ],
        }),
      ),
    );

    render(<DevWorkbenchView />);

    const fileInput = screen.getByLabelText(/Reviewed CSV file/i);
    const csvFile = new File(['question_id\n1'], 'checker_review_template.csv', {
      type: 'text/csv',
    });
    await user.upload(fileInput, csvFile);
    await user.click(screen.getByRole('button', { name: /Upload & Import CSV/i }));

    expect(await screen.findByText(/Validation errors \(2\)/i)).toBeInTheDocument();
    expect(screen.getByText('Row 3: missing checker_2_quoted_clause')).toBeInTheDocument();
    expect(screen.getByText('Row 4: invalid rejected_option_letters token X')).toBeInTheDocument();
    expect(screen.getByText('Total Rows').nextElementSibling).toHaveTextContent('3');
    expect(screen.getByText('Verified').nextElementSibling).toHaveTextContent('1');
    expect(screen.getByText('Rejected').nextElementSibling).toHaveTextContent('1');
    expect(screen.getByText('Draft').nextElementSibling).toHaveTextContent('1');

    vi.unstubAllGlobals();
  });

  it('renders backend 400 ApiError message on distinct checker failure', async () => {
    const user = userEvent.setup();
    vi.stubGlobal(
      'fetch',
      vi.fn().mockResolvedValue(
        jsonResponse(
          {
            timestamp: '2026-12-22T04:00:00Z',
            status: 400,
            error: 'Bad Request',
            message: 'Row 2: checker_1 and checker_2 must be distinct (alice)',
            path: '/api/dev/review/import-csv',
          },
          400,
        ),
      ),
    );

    render(<DevWorkbenchView />);

    const fileInput = screen.getByLabelText(/Reviewed CSV file/i);
    const csvFile = new File(['bad csv'], 'reviewed.csv', { type: 'text/csv' });
    await user.upload(fileInput, csvFile);
    await user.click(screen.getByRole('button', { name: /Upload & Import CSV/i }));

    expect(
      await screen.findByText(/Row 2: checker_1 and checker_2 must be distinct \(alice\)/i),
    ).toBeInTheDocument();

    vi.unstubAllGlobals();
  });
});
