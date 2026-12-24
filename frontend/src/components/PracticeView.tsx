import { useEffect, useMemo, useRef, useState } from 'react';
import { useLocalStore } from '../lib/localStore';
import { useProfile, type Profile } from '../lib/profile';
import { clearPracticeIntent, peekPracticeIntent } from '../lib/practiceIntent';
import {
  attemptStore,
  bookmarkStore,
  latestWrongIds,
  matchesTrack,
  recordAttempt,
  sectionStats,
  toggleBookmark,
} from '../lib/progress';
import { groupSections, useQuestionBank } from '../lib/questionBank';
import {
  DIFFICULTY_LABELS,
  EXAM_TRACK_LABELS,
  LANGUAGE_OPTIONS,
  READING_LEVEL_LABELS,
  type ExamTrack,
  type LanguageQueryCode,
  type StudentQuestionDto,
} from '../types/api';
import { Meter } from './Meter';
import { QuestionCard } from './QuestionCard';

type Stage = 'setup' | 'session' | 'summary';

interface PoolFilters {
  track: ExamTrack | '';
  language: LanguageQueryCode | '';
  difficulty: number | '';
  readingLevel: Profile['readingLevel'] | '';
}

function filterPool(questions: StudentQuestionDto[], f: PoolFilters): StudentQuestionDto[] {
  return questions.filter(
    (q) =>
      matchesTrack(q, f.track) &&
      (f.language === '' || q.language.toLowerCase() === f.language) &&
      (f.difficulty === '' || q.difficultyLevel === f.difficulty) &&
      (f.readingLevel === '' || q.readingLevel === f.readingLevel),
  );
}

export function PracticeView() {
  const [profile] = useProfile();
  const bank = useQuestionBank();
  const attempts = useLocalStore(attemptStore);
  const bookmarks = useLocalStore(bookmarkStore);

  const [track, setTrack] = useState<ExamTrack | ''>(profile.tracks[0] ?? '');
  const [language, setLanguage] = useState<LanguageQueryCode | ''>(profile.language);
  const [difficulty, setDifficulty] = useState<number | ''>('');
  const [matchReading, setMatchReading] = useState(false);

  const [stage, setStage] = useState<Stage>('setup');
  const [queue, setQueue] = useState<StudentQuestionDto[]>([]);
  const [index, setIndex] = useState(0);
  const [results, setResults] = useState<Record<number, boolean>>({});

  const [intent] = useState(peekPracticeIntent);
  const intentApplied = useRef(false);

  const filters: PoolFilters = {
    track,
    language,
    difficulty,
    readingLevel: matchReading ? profile.readingLevel : '',
  };
  const pool = useMemo(
    () => filterPool(bank.questions, filters),
    // eslint-disable-next-line react-hooks/exhaustive-deps
    [bank.questions, track, language, difficulty, matchReading, profile.readingLevel],
  );
  const sections = useMemo(() => groupSections(pool), [pool]);
  const stats = useMemo(() => sectionStats(attempts), [attempts]);

  const wrongIds = useMemo(() => new Set(latestWrongIds(attempts)), [attempts]);
  const mistakeQuestions = bank.questions.filter((q) => wrongIds.has(q.id));
  const savedQuestions = bank.questions.filter((q) => bookmarks.includes(q.id));

  function start(questions: StudentQuestionDto[]) {
    if (questions.length === 0) {
      return;
    }
    setQueue(questions);
    setIndex(0);
    setResults({});
    setStage('session');
  }

  useEffect(() => {
    if (intentApplied.current || bank.status !== 'ready' || !intent) {
      return;
    }
    intentApplied.current = true;
    clearPracticeIntent();
    if (intent.kind === 'mistakes') {
      start(mistakeQuestions);
    } else if (intent.kind === 'bookmarks') {
      start(savedQuestions);
    } else {
      const group = groupSections(filterPool(bank.questions, filters))
        .flatMap((d) => d.clauses)
        .find((c) => c.id === intent.id);
      if (group) {
        start(bank.questions.filter((q) => group.questionIds.includes(q.id)));
      }
    }
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [bank.status]);

  if (bank.status === 'loading') {
    return <p className="state-note">Loading verified questions…</p>;
  }

  if (bank.status === 'error') {
    return (
      <div className="card" role="alert">
        <h2>Can’t load questions</h2>
        <p>{bank.error}</p>
        <button type="button" className="btn btn-primary" onClick={bank.reload}>
          Try again
        </button>
      </div>
    );
  }

  if (stage === 'session' && queue[index]) {
    const q = queue[index];
    return (
      <section className="practice-session" aria-label="Practice session">
        <div className="session-bar">
          <button type="button" className="btn btn-ghost btn-sm" onClick={() => setStage('setup')}>
            ← Sections
          </button>
          <div className="session-progress">
            <Meter value={index + (q.id in results ? 1 : 0)} max={queue.length} label="Session progress" />
            <span>
              Question {index + 1} of {queue.length}
            </span>
          </div>
        </div>
        <QuestionCard
          key={q.id}
          question={q}
          bookmarked={bookmarks.includes(q.id)}
          isLast={index + 1 === queue.length}
          onToggleBookmark={() => toggleBookmark(q.id)}
          onAnswer={(selected) => {
            recordAttempt(q, selected);
            setResults((prev) => ({ ...prev, [q.id]: selected === q.correctOption }));
          }}
          onNext={() => (index + 1 < queue.length ? setIndex(index + 1) : setStage('summary'))}
        />
      </section>
    );
  }

  if (stage === 'summary') {
    const total = queue.length;
    const right = Object.values(results).filter(Boolean).length;
    const wrong = queue.filter((q) => results[q.id] === false);
    return (
      <section className="card summary-card" aria-label="Session results">
        <h2>Session complete</h2>
        <p className="summary-score">
          {right} of {total} correct
        </p>
        <Meter value={right} max={total} label="Correct answers" />
        <div className="summary-actions">
          {wrong.length > 0 && (
            <button type="button" className="btn btn-primary" onClick={() => start(wrong)}>
              Review {wrong.length} mistake{wrong.length === 1 ? '' : 's'}
            </button>
          )}
          <button type="button" className="btn btn-secondary" onClick={() => setStage('setup')}>
            Back to sections
          </button>
        </div>
      </section>
    );
  }

  if (bank.questions.length === 0) {
    return (
      <div className="card empty-card">
        <h2>No verified questions available yet</h2>
        <p>
          Practice opens as soon as the first questions have been checked against the official source by
          two people. Unchecked drafts are never shown to students.
        </p>
      </div>
    );
  }

  return (
    <div className="practice-setup">
      <header className="page-head">
        <h1>Practice</h1>
        <p>Every question here was checked against the official document by two people.</p>
      </header>

      <div className="quick-grid">
        <button
          type="button"
          className="quick-card"
          disabled={mistakeQuestions.length === 0}
          onClick={() => start(mistakeQuestions)}
        >
          <strong>Mistake notebook</strong>
          <span>
            {mistakeQuestions.length === 0
              ? 'Nothing to revise yet'
              : `${mistakeQuestions.length} to revise`}
          </span>
        </button>
        <button
          type="button"
          className="quick-card"
          disabled={savedQuestions.length === 0}
          onClick={() => start(savedQuestions)}
        >
          <strong>Saved questions</strong>
          <span>{savedQuestions.length === 0 ? 'None saved yet' : `${savedQuestions.length} saved`}</span>
        </button>
      </div>

      <section className="card" aria-label="Filters">
        <h2>Choose what to practise</h2>
        <div className="filters-grid">
          <div className="field">
            <label htmlFor="f-track">Exam Track</label>
            <select id="f-track" value={track} onChange={(e) => setTrack(e.target.value as ExamTrack | '')}>
              <option value="">All tracks</option>
              {(Object.keys(EXAM_TRACK_LABELS) as ExamTrack[]).map((t) => (
                <option key={t} value={t}>
                  {EXAM_TRACK_LABELS[t]}
                </option>
              ))}
            </select>
          </div>
          <div className="field">
            <label htmlFor="f-language">Language</label>
            <select
              id="f-language"
              value={language}
              onChange={(e) => setLanguage(e.target.value as LanguageQueryCode | '')}
            >
              <option value="">All languages</option>
              {LANGUAGE_OPTIONS.map((l) => (
                <option key={l.code} value={l.code} disabled={!l.enabled}>
                  {l.label} ({l.nativeLabel}){l.enabled ? '' : ` — ${l.disabledReason}`}
                </option>
              ))}
            </select>
          </div>
          <div className="field">
            <label htmlFor="f-difficulty">Difficulty Level (1–3)</label>
            <select
              id="f-difficulty"
              value={difficulty}
              onChange={(e) => setDifficulty(e.target.value === '' ? '' : Number(e.target.value))}
            >
              <option value="">Any difficulty</option>
              {[1, 2, 3].map((d) => (
                <option key={d} value={d}>
                  {DIFFICULTY_LABELS[d]}
                </option>
              ))}
            </select>
          </div>
        </div>
        <label className="check-row">
          <input
            type="checkbox"
            checked={matchReading}
            onChange={(e) => setMatchReading(e.target.checked)}
          />
          <span>
            Only questions with my reading level ({READING_LEVEL_LABELS[profile.readingLevel]})
            <small> — the wording style of explanations, separate from difficulty</small>
          </span>
        </label>
      </section>

      {pool.length === 0 ? (
        <div className="card empty-card">
          <h2>No verified questions match these choices</h2>
          <p>Try “All tracks”, “All languages” or “Any difficulty”.</p>
        </div>
      ) : (
        <section aria-label="Sections">
          <div className="section-head">
            <h2>Sections</h2>
            <button type="button" className="btn btn-primary" onClick={() => start(pool)}>
              Practise all {pool.length} question{pool.length === 1 ? '' : 's'}
            </button>
          </div>
          {sections.map((doc) => (
            <div key={doc.documentTitle} className="card section-doc">
              <h3>{doc.documentTitle}</h3>
              <ul className="section-list">
                {doc.clauses.map((clause) => {
                  const stat = stats.get(clause.id);
                  const percent = stat ? Math.round((stat.correct / stat.answered) * 100) : null;
                  return (
                    <li key={clause.id}>
                      <button
                        type="button"
                        className="section-row"
                        onClick={() => start(pool.filter((q) => clause.questionIds.includes(q.id)))}
                      >
                        <span className="section-main">
                          <strong>{clause.clauseRef}</strong>
                          <small>
                            Page {clause.pageNumber} · {clause.questionIds.length} question
                            {clause.questionIds.length === 1 ? '' : 's'}
                          </small>
                        </span>
                        <span className="section-score">
                          {percent === null ? (
                            <small>Not started</small>
                          ) : (
                            <>
                              <Meter
                                value={percent}
                                max={100}
                                label={`Accuracy in ${clause.clauseRef}`}
                                tone={percent < 50 ? 'warn' : 'accent'}
                              />
                              <small>{percent}% correct</small>
                            </>
                          )}
                        </span>
                      </button>
                    </li>
                  );
                })}
              </ul>
            </div>
          ))}
        </section>
      )}
    </div>
  );
}
