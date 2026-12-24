import { useState } from 'react';
import { useLocalStore } from '../lib/localStore';
import { profileStore, useProfile } from '../lib/profile';
import { accuracy, attemptStore, bookmarkStore, clearAllLocalData } from '../lib/progress';
import {
  EXAM_TRACK_LABELS,
  LANGUAGE_OPTIONS,
  READING_LEVEL_LABELS,
  type ExamTrack,
  type ReadingLevel,
} from '../types/api';

const GOALS = [5, 10, 20, 30];

const READING_HELP: Record<ReadingLevel, string> = {
  SIMPLE: 'Short sentences and everyday words',
  STANDARD: 'Clear, normal wording',
  ADVANCED: 'Full official terminology',
};

export function ProfileView() {
  const [profile, update] = useProfile();
  const attempts = useLocalStore(attemptStore);
  const bookmarks = useLocalStore(bookmarkStore);
  const [confirmDelete, setConfirmDelete] = useState(false);
  const [deleted, setDeleted] = useState(false);
  const acc = accuracy(attempts);

  function toggleTrack(track: ExamTrack) {
    const next = profile.tracks.includes(track)
      ? profile.tracks.filter((t) => t !== track)
      : [...profile.tracks, track];
    update({ tracks: next });
  }

  function downloadData() {
    const blob = new Blob(
      [JSON.stringify({ exportedAt: new Date().toISOString(), profile, attempts, bookmarks }, null, 2)],
      { type: 'application/json' },
    );
    const url = URL.createObjectURL(blob);
    const link = document.createElement('a');
    link.href = url;
    link.download = 'dakprep-my-data.json';
    link.click();
    URL.revokeObjectURL(url);
  }

  function deleteEverything() {
    profileStore.reset();
    clearAllLocalData();
    setConfirmDelete(false);
    setDeleted(true);
  }

  return (
    <div className="profile">
      <header className="page-head">
        <h1>Profile</h1>
        <p>Saved automatically, on this device only.</p>
      </header>

      <section className="card profile-section" aria-labelledby="p-exams">
        <h2 id="p-exams">Your exams</h2>
        <p className="muted">Choose any combination. Practice shows only questions for the exams you pick.</p>
        <div className="choice-grid">
          {(Object.keys(EXAM_TRACK_LABELS) as ExamTrack[]).map((track) => (
            <label key={track} className={`choice${profile.tracks.includes(track) ? ' is-on' : ''}`}>
              <input
                type="checkbox"
                checked={profile.tracks.includes(track)}
                onChange={() => toggleTrack(track)}
              />
              <span>{EXAM_TRACK_LABELS[track]}</span>
            </label>
          ))}
        </div>
        <div className="field">
          <label htmlFor="profile-circle">Your Postal Circle</label>
          <input
            id="profile-circle"
            type="text"
            maxLength={60}
            value={profile.circle}
            onChange={(e) => update({ circle: e.target.value })}
            placeholder="e.g. Maharashtra"
          />
          <p className="field-hint">Type it as written in your notification. Rules and languages can differ by Circle.</p>
        </div>
      </section>

      <section className="card profile-section" aria-labelledby="p-lang">
        <h2 id="p-lang">Language and wording</h2>
        <div className="field">
          <label htmlFor="profile-language">Question language</label>
          <select
            id="profile-language"
            value={profile.language}
            onChange={(e) => update({ language: e.target.value === 'hi' ? 'hi' : 'en' })}
          >
            {LANGUAGE_OPTIONS.map((l) => (
              <option key={l.code} value={l.code} disabled={!l.enabled}>
                {l.label} ({l.nativeLabel}){l.enabled ? '' : ` — ${l.disabledReason}`}
              </option>
            ))}
          </select>
        </div>
        <fieldset className="radio-group">
          <legend>Reading level</legend>
          <p className="field-hint">How the explanations are worded. This is separate from how hard a question is.</p>
          {(Object.keys(READING_LEVEL_LABELS) as ReadingLevel[]).map((level) => (
            <label key={level} className="radio-row">
              <input
                type="radio"
                name="reading-level"
                checked={profile.readingLevel === level}
                onChange={() => update({ readingLevel: level })}
              />
              <span>
                <strong>{READING_LEVEL_LABELS[level]}</strong>
                <small>{READING_HELP[level]}</small>
              </span>
            </label>
          ))}
        </fieldset>
      </section>

      <section className="card profile-section" aria-labelledby="p-goal">
        <h2 id="p-goal">Study goals</h2>
        <div className="field">
          <span className="field-label" id="goal-label">
            Questions per day
          </span>
          <div className="pill-row" role="group" aria-labelledby="goal-label">
            {GOALS.map((g) => (
              <button
                key={g}
                type="button"
                className={`pill${profile.dailyGoal === g ? ' is-on' : ''}`}
                aria-pressed={profile.dailyGoal === g}
                onClick={() => update({ dailyGoal: g })}
              >
                {g}
              </button>
            ))}
          </div>
        </div>
        <div className="field">
          <label htmlFor="profile-exam-date">Exam date (optional)</label>
          <input
            id="profile-exam-date"
            type="date"
            value={profile.examDate}
            onChange={(e) => update({ examDate: e.target.value })}
          />
          <p className="field-hint">Used only for the countdown on Home. Confirm the real date in your notification.</p>
        </div>
      </section>

      <section className="card profile-section" aria-labelledby="p-data">
        <h2 id="p-data">Your data</h2>
        <p>
          {acc.answered} answer{acc.answered === 1 ? '' : 's'} recorded · {bookmarks.length} saved question
          {bookmarks.length === 1 ? '' : 's'}.
        </p>
        <p className="muted">
          Your profile and progress are stored in this browser only. There is no account yet. If you report a
          question, the email you type is sent to the app owner so they can reply.
        </p>
        <div className="summary-actions">
          <button type="button" className="btn btn-secondary" onClick={downloadData}>
            Download my data
          </button>
          {!confirmDelete ? (
            <button type="button" className="btn btn-danger" onClick={() => setConfirmDelete(true)}>
              Delete my data on this device
            </button>
          ) : (
            <span className="confirm-row" role="alert">
              Delete your profile, progress and saved questions?
              <button type="button" className="btn btn-danger btn-sm" onClick={deleteEverything}>
                Yes, delete
              </button>
              <button type="button" className="btn btn-ghost btn-sm" onClick={() => setConfirmDelete(false)}>
                Cancel
              </button>
            </span>
          )}
        </div>
        {deleted && <p className="alert alert-success" role="status">Your data on this device was deleted.</p>}
      </section>

      <section className="card profile-section" aria-labelledby="p-about">
        <h2 id="p-about">About DakPrep</h2>
        <p className="muted">
          DakPrep is a free, independent study tool. It is not affiliated with the Department of Posts. Always
          confirm rules on indiapost.gov.in and in your official notification. Questions shown here are checked
          by people, but mistakes can still happen — use “Report this answer” if something looks wrong.
        </p>
      </section>
    </div>
  );
}
