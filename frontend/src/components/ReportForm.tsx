import { useState, type FormEvent } from 'react';
import { reportQuestion } from '../api/client';
import type { ReportQuestionResponse } from '../types/api';

interface ReportFormProps {
  questionId: number;
  onClose: () => void;
}

export function ReportForm({ questionId, onClose }: ReportFormProps) {
  const [email, setEmail] = useState('');
  const [reason, setReason] = useState('');
  const [submitting, setSubmitting] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [result, setResult] = useState<ReportQuestionResponse | null>(null);

  async function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    setError(null);

    const trimmedEmail = email.trim();
    const trimmedReason = reason.trim();
    if (!trimmedEmail || !trimmedReason) {
      setError('Please enter your email address and explain what looks wrong.');
      return;
    }

    setSubmitting(true);
    try {
      const response = await reportQuestion(questionId, {
        reporterEmail: trimmedEmail,
        reason: trimmedReason,
      });
      setResult(response);
      setReason('');
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Failed to submit report.');
    } finally {
      setSubmitting(false);
    }
  }

  return (
    <div className="report-panel" role="region" aria-label="Report this answer">
      <div className="report-panel-header">
        <strong>Report this answer</strong>
        <button
          type="button"
          className="btn btn-ghost btn-sm"
          onClick={onClose}
        >
          Close
        </button>
      </div>

      {result ? (
        <div className="alert alert-success" role="status">
          Report #{result.reportId} submitted for Question #{result.questionId} ({result.status}). Thank you — reports are reviewed weekly.
        </div>
      ) : (
        <form onSubmit={(e) => void handleSubmit(e)} className="report-form" noValidate>
          <div className="field">
            <label htmlFor={`report-email-${questionId}`}>Your email</label>
            <input
              id={`report-email-${questionId}`}
              type="email"
              value={email}
              onChange={(e) => setEmail(e.target.value)}
              placeholder="name@example.com"
              required
              autoComplete="email"
            />
          </div>

          <div className="field">
            <label htmlFor={`report-reason-${questionId}`}>What looks incorrect or outdated?</label>
            <textarea
              id={`report-reason-${questionId}`}
              rows={2}
              value={reason}
              onChange={(e) => setReason(e.target.value)}
              placeholder="Cite clause/SB order if known…"
              required
            />
          </div>

          {error && (
            <div className="alert alert-danger" role="alert">
              {error}
            </div>
          )}

          <div className="report-actions">
            <button
              type="submit"
              className="btn btn-primary btn-sm"
              disabled={submitting}
            >
              {submitting ? 'Submitting…' : 'Submit report'}
            </button>
            <button
              type="button"
              className="btn btn-secondary btn-sm"
              onClick={onClose}
              disabled={submitting}
            >
              Cancel
            </button>
          </div>
        </form>
      )}
    </div>
  );
}
