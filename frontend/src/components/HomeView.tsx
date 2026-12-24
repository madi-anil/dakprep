import { useMemo } from 'react';
import { useLocalStore } from '../lib/localStore';
import { daysUntil, useProfile } from '../lib/profile';
import { setPracticeIntent } from '../lib/practiceIntent';
import {
  accuracy,
  attemptStore,
  bookmarkStore,
  last7Days,
  latestWrongIds,
  streakDays,
  todayCount,
  weakestSections,
} from '../lib/progress';
import { useQuestionBank } from '../lib/questionBank';
import { EXAM_TRACK_LABELS } from '../types/api';
import { Meter } from './Meter';

function goTo(route: 'practice' | 'profile') {
  window.location.hash = `#/${route}`;
}

export function HomeView() {
  const [profile] = useProfile();
  const attempts = useLocalStore(attemptStore);
  const bookmarks = useLocalStore(bookmarkStore);
  const bank = useQuestionBank();

  const today = todayCount(attempts);
  const streak = streakDays(attempts);
  const acc = accuracy(attempts);
  const week = useMemo(() => last7Days(attempts), [attempts]);
  const weak = useMemo(() => weakestSections(attempts), [attempts]);
  const weekMax = Math.max(1, ...week.map((d) => d.count));
  const examDays = daysUntil(profile.examDate);

  const available = bank.questions.filter(
    (q) =>
      (profile.tracks.length === 0 || q.tracks.some((t) => profile.tracks.includes(t))) &&
      q.language.toLowerCase() === profile.language,
  ).length;
  const bankIds = new Set(bank.questions.map((q) => q.id));
  const mistakes = latestWrongIds(attempts).filter((id) => bankIds.has(id)).length;
  const saved = bookmarks.filter((id) => bankIds.has(id)).length;

  return (
    <div className="home">
      <header className="page-head">
        <h1>Today</h1>
        <p>
          {profile.tracks.length === 0
            ? 'Choose your exam to get started.'
            : `Preparing for ${profile.tracks.map((t) => EXAM_TRACK_LABELS[t]).join(' · ')}`}
          {profile.circle && ` — ${profile.circle} Circle`}
        </p>
      </header>

      {profile.tracks.length === 0 && (
        <div className="card callout">
          <h2>Set up your exams</h2>
          <p>
            Pick one, two or all three exams. Practice shows only questions for the exams you choose.
          </p>
          <button type="button" className="btn btn-primary" onClick={() => goTo('profile')}>
            Choose my exams
          </button>
        </div>
      )}

      <section className="card goal-card" aria-label="Daily goal">
        <div className="goal-head">
          <h2>Daily goal</h2>
          <strong>
            {today} / {profile.dailyGoal}
          </strong>
        </div>
        <Meter value={today} max={profile.dailyGoal} label="Questions answered today" />
        <p className="muted">
          {today >= profile.dailyGoal
            ? 'Goal reached for today. Anything more is a bonus.'
            : `${profile.dailyGoal - today} more question${profile.dailyGoal - today === 1 ? '' : 's'} to reach today’s goal.`}
        </p>
        <button
          type="button"
          className="btn btn-primary"
          onClick={() => goTo('practice')}
          disabled={bank.status === 'ready' && bank.questions.length === 0}
        >
          {attempts.length === 0 ? 'Start practising' : 'Continue practising'}
        </button>
        {bank.status === 'ready' && bank.questions.length === 0 && (
          <p className="muted">No verified questions yet — practice opens once the first set is checked.</p>
        )}
        {bank.status === 'ready' && bank.questions.length > 0 && (
          <p className="muted">
            {available} verified question{available === 1 ? '' : 's'} available for your choices.
          </p>
        )}
      </section>

      <section className="stat-grid" aria-label="Your numbers">
        <div className="card stat">
          <span className="stat-value">{streak}</span>
          <span className="stat-label">day streak</span>
        </div>
        <div className="card stat">
          <span className="stat-value">{acc.percent === null ? '—' : `${acc.percent}%`}</span>
          <span className="stat-label">{acc.percent === null ? 'accuracy after 5 answers' : 'accuracy'}</span>
        </div>
        <div className="card stat">
          <span className="stat-value">{acc.answered}</span>
          <span className="stat-label">answered</span>
        </div>
      </section>

      <section className="card" aria-label="Last 7 days">
        <h2>Last 7 days</h2>
        <ol className="week-bars">
          {week.map((d) => (
            <li key={d.key}>
              <span className="week-bar" aria-hidden="true">
                <span style={{ height: `${Math.round((d.count / weekMax) * 100)}%` }} />
              </span>
              <span className="week-count">{d.count}</span>
              <span className="week-day">{d.weekday}</span>
            </li>
          ))}
        </ol>
      </section>

      {examDays !== null && (
        <section className="card" aria-label="Exam date">
          <h2>Your exam date</h2>
          <p className="big-number">
            {examDays > 0
              ? `${examDays} day${examDays === 1 ? '' : 's'} to go`
              : examDays === 0
                ? 'Today'
                : 'Date has passed — update it in Profile'}
          </p>
          <p className="muted">Based on the date you entered. Check your official admit card and notification.</p>
        </section>
      )}

      {weak.length > 0 && (
        <section className="card" aria-label="Needs attention">
          <h2>Needs attention</h2>
          <ul className="weak-list">
            {weak.map((s) => (
              <li key={s.id}>
                <div>
                  <strong>{s.clauseRef}</strong>
                  <small>
                    {s.documentTitle} · {s.percent}% correct over {s.answered} answers
                  </small>
                </div>
                <button
                  type="button"
                  className="btn btn-secondary btn-sm"
                  onClick={() => {
                    setPracticeIntent({ kind: 'section', id: s.id });
                    goTo('practice');
                  }}
                >
                  Practise
                </button>
              </li>
            ))}
          </ul>
        </section>
      )}

      {(mistakes > 0 || saved > 0) && (
        <section className="quick-grid" aria-label="Revision">
          {mistakes > 0 && (
            <button
              type="button"
              className="quick-card"
              onClick={() => {
                setPracticeIntent({ kind: 'mistakes' });
                goTo('practice');
              }}
            >
              <strong>Mistake notebook</strong>
              <span>{mistakes} to revise</span>
            </button>
          )}
          {saved > 0 && (
            <button
              type="button"
              className="quick-card"
              onClick={() => {
                setPracticeIntent({ kind: 'bookmarks' });
                goTo('practice');
              }}
            >
              <strong>Saved questions</strong>
              <span>{saved} saved</span>
            </button>
          )}
        </section>
      )}
    </div>
  );
}
