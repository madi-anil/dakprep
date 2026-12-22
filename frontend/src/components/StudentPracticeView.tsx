import { useCallback, useEffect, useState } from 'react';
import { fetchPracticeQuestions } from '../api/client';
import {
  DIFFICULTY_LABELS,
  EXAM_TRACK_LABELS,
  LANGUAGE_OPTIONS,
  READING_LEVEL_LABELS,
  type ExamTrack,
  type LanguageQueryCode,
  type ReadingLevel,
  type StudentQuestionDto,
} from '../types/api';
import { QuestionCard } from './QuestionCard';
import './StudentPracticeView.css';

export function StudentPracticeView() {
  const [track, setTrack] = useState<ExamTrack | ''>('');
  const [language, setLanguage] = useState<LanguageQueryCode | ''>('');
  const [difficultyLevel, setDifficultyLevel] = useState<number | ''>('');
  const [readingLevel, setReadingLevel] = useState<ReadingLevel | ''>('');

  const [questions, setQuestions] = useState<StudentQuestionDto[]>([]);
  const [currentIndex, setCurrentIndex] = useState(0);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);

  const loadQuestions = useCallback(
    async (signal?: AbortSignal) => {
      setLoading(true);
      setError(null);
      try {
        const list = await fetchPracticeQuestions(
          {
            track,
            language,
            difficultyLevel,
            readingLevel,
          },
          signal,
        );
        setQuestions(list);
        setCurrentIndex(0);
      } catch (err) {
        if (err instanceof DOMException && err.name === 'AbortError') {
          return;
        }
        setQuestions([]);
        setError(
          err instanceof Error
            ? err.message
            : 'Could not load verified practice questions.',
        );
      } finally {
        setLoading(false);
      }
    },
    [track, language, difficultyLevel, readingLevel],
  );

  useEffect(() => {
    const controller = new AbortController();
    void loadQuestions(controller.signal);
    return () => controller.abort();
  }, [loadQuestions]);

  const currentQuestion = questions[currentIndex] ?? null;
  const hasFilters = Boolean(track || language || difficultyLevel || readingLevel);

  function resetFilters() {
    setTrack('');
    setLanguage('');
    setDifficultyLevel('');
    setReadingLevel('');
  }

  return (
    <section
      id="panel-practice"
      role="tabpanel"
      aria-labelledby="tab-practice"
      className="practice-view"
    >
      <div className="card filters-card">
        <div className="filters-header">
          <div>
            <h2>Student Practice</h2>
            <p className="filters-subtitle">
              Shows only two-checker <strong>VERIFIED</strong> questions with official citations.
            </p>
          </div>
          {hasFilters && (
            <button
              type="button"
              className="btn btn-ghost btn-sm"
              onClick={resetFilters}
            >
              Clear filters
            </button>
          )}
        </div>

        <div className="filters-grid">
          <div className="field">
            <label htmlFor="filter-track">Exam Track</label>
            <select
              id="filter-track"
              value={track}
              onChange={(e) => setTrack(e.target.value as ExamTrack | '')}
            >
              <option value="">All tracks</option>
              {(Object.keys(EXAM_TRACK_LABELS) as ExamTrack[]).map((t) => (
                <option key={t} value={t}>
                  {EXAM_TRACK_LABELS[t]}
                </option>
              ))}
            </select>
            <span className="field-hint">Shared question bank by track</span>
          </div>

          <div className="field">
            <label htmlFor="filter-language">Language</label>
            <select
              id="filter-language"
              value={language}
              onChange={(e) => setLanguage(e.target.value as LanguageQueryCode | '')}
            >
              <option value="">All active languages</option>
              {LANGUAGE_OPTIONS.map((lang) => (
                <option
                  key={lang.code}
                  value={lang.code}
                  disabled={!lang.enabled}
                >
                  {lang.label}
                  {lang.nativeLabel !== lang.label ? ` (${lang.nativeLabel})` : ''}
                  {!lang.enabled && lang.disabledReason ? ` — ${lang.disabledReason}` : ''}
                </option>
              ))}
            </select>
            <span className="field-hint">English &amp; Hindi active</span>
          </div>

          <div className="field">
            <label htmlFor="filter-difficulty">Difficulty Level (1–3)</label>
            <select
              id="filter-difficulty"
              value={difficultyLevel === '' ? '' : String(difficultyLevel)}
              onChange={(e) =>
                setDifficultyLevel(e.target.value === '' ? '' : Number(e.target.value))
              }
            >
              <option value="">All difficulties</option>
              {[1, 2, 3].map((lvl) => (
                <option key={lvl} value={lvl}>
                  {DIFFICULTY_LABELS[lvl]}
                </option>
              ))}
            </select>
            <span className="field-hint">Rule / question complexity</span>
          </div>

          <div className="field">
            <label htmlFor="filter-reading">Reading Level</label>
            <select
              id="filter-reading"
              value={readingLevel}
              onChange={(e) => setReadingLevel(e.target.value as ReadingLevel | '')}
            >
              <option value="">All reading levels</option>
              {(Object.keys(READING_LEVEL_LABELS) as ReadingLevel[]).map((lvl) => (
                <option key={lvl} value={lvl}>
                  {READING_LEVEL_LABELS[lvl]}
                </option>
              ))}
            </select>
            <span className="field-hint">Explanation wording style</span>
          </div>
        </div>

        <div className="language-unlock-note">
          <span>Regional queue:</span>
          <span className="badge badge-neutral">Telugu — Unlocks after native review</span>
          <span className="badge badge-neutral">Marathi — Unlocks after native review</span>
        </div>
      </div>

      {loading && (
        <div className="card empty-state" role="status">
          <p>Loading verified practice questions…</p>
        </div>
      )}

      {!loading && error && (
        <div className="alert alert-danger" role="alert">
          {error}{' '}
          <button
            type="button"
            className="btn btn-secondary btn-sm"
            onClick={() => void loadQuestions()}
          >
            Retry
          </button>
        </div>
      )}

      {!loading && !error && questions.length === 0 && (
        <div className="card empty-state" role="status">
          <h3>No verified questions available yet</h3>
          <p>
            {hasFilters
              ? 'No VERIFIED questions match your current filters. Try clearing one or more filters.'
              : 'Draft and unverified questions are strictly hidden from Student Practice until two distinct checkers approve all 4 options and quote the official clause.'}
          </p>
          <p className="field-hint">
            Use the Dev Checker Workbench (DEV ONLY) tab to draft questions, export CSV for Google Sheets review, and import completed reviews.
          </p>
        </div>
      )}

      {!loading && !error && currentQuestion && (
        <>
          {questions.length > 1 && (
            <div className="pager-row">
              <button
                type="button"
                className="btn btn-secondary btn-sm"
                onClick={() => setCurrentIndex((idx) => Math.max(0, idx - 1))}
                disabled={currentIndex === 0}
              >
                Previous
              </button>
              <span className="field-hint">
                Showing {currentIndex + 1} of {questions.length} verified questions
              </span>
              <button
                type="button"
                className="btn btn-secondary btn-sm"
                onClick={() =>
                  setCurrentIndex((idx) => Math.min(questions.length - 1, idx + 1))
                }
                disabled={currentIndex === questions.length - 1}
              >
                Next
              </button>
            </div>
          )}

          <QuestionCard
            key={currentQuestion.id}
            question={currentQuestion}
            index={currentIndex}
            total={questions.length}
          />
        </>
      )}
    </section>
  );
}
