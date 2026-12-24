import { createLocalStore } from './localStore';
import type { ExamTrack, OptionLabel, StudentQuestionDto } from '../types/api';

export interface Attempt {
  questionId: number;
  selected: OptionLabel;
  correct: boolean;
  /** ISO timestamp */
  at: string;
  difficulty: number;
  documentTitle: string;
  clauseRef: string;
}

const MAX_ATTEMPTS = 2000;
const LABELS: OptionLabel[] = ['A', 'B', 'C', 'D'];

function sanitizeAttempts(raw: unknown): Attempt[] {
  if (!Array.isArray(raw)) {
    return [];
  }
  return raw
    .filter((a): a is Attempt => {
      if (typeof a !== 'object' || a === null) return false;
      const r = a as Record<string, unknown>;
      return (
        typeof r.questionId === 'number' &&
        LABELS.includes(r.selected as OptionLabel) &&
        typeof r.correct === 'boolean' &&
        typeof r.at === 'string' &&
        !Number.isNaN(Date.parse(r.at)) &&
        typeof r.difficulty === 'number' &&
        typeof r.documentTitle === 'string' &&
        typeof r.clauseRef === 'string'
      );
    })
    .slice(-MAX_ATTEMPTS);
}

function sanitizeIds(raw: unknown): number[] {
  return Array.isArray(raw)
    ? Array.from(new Set(raw.filter((n): n is number => typeof n === 'number')))
    : [];
}

export const attemptStore = createLocalStore<Attempt[]>('dakprep.attempts.v1', [], sanitizeAttempts);
export const bookmarkStore = createLocalStore<number[]>('dakprep.bookmarks.v1', [], sanitizeIds);

export function recordAttempt(
  question: StudentQuestionDto,
  selected: OptionLabel,
  now: Date = new Date(),
) {
  attemptStore.set((prev) =>
    [
      ...prev,
      {
        questionId: question.id,
        selected,
        correct: selected === question.correctOption,
        at: now.toISOString(),
        difficulty: question.difficultyLevel,
        documentTitle: question.citation.documentTitle,
        clauseRef: question.citation.clauseRef,
      },
    ].slice(-MAX_ATTEMPTS),
  );
}

export function toggleBookmark(questionId: number) {
  bookmarkStore.set((prev) =>
    prev.includes(questionId) ? prev.filter((id) => id !== questionId) : [...prev, questionId],
  );
}

export function clearAllLocalData() {
  attemptStore.reset();
  bookmarkStore.reset();
}

/** Local calendar day, e.g. 2026-12-22. */
export function dayKey(date: Date): string {
  const mm = String(date.getMonth() + 1).padStart(2, '0');
  const dd = String(date.getDate()).padStart(2, '0');
  return `${date.getFullYear()}-${mm}-${dd}`;
}

export function todayCount(attempts: Attempt[], now: Date = new Date()): number {
  const today = dayKey(now);
  return attempts.filter((a) => dayKey(new Date(a.at)) === today).length;
}

/** Consecutive study days ending today (or yesterday, so a streak is not lost before the student studies today). */
export function streakDays(attempts: Attempt[], now: Date = new Date()): number {
  const days = new Set(attempts.map((a) => dayKey(new Date(a.at))));
  const cursor = new Date(now.getFullYear(), now.getMonth(), now.getDate());
  if (!days.has(dayKey(cursor))) {
    cursor.setDate(cursor.getDate() - 1);
  }
  let count = 0;
  while (days.has(dayKey(cursor))) {
    count += 1;
    cursor.setDate(cursor.getDate() - 1);
  }
  return count;
}

export interface Accuracy {
  answered: number;
  correct: number;
  /** null until there are enough answers to mean something. */
  percent: number | null;
}

export const MIN_ANSWERS_FOR_PERCENT = 5;

export function accuracy(attempts: Attempt[]): Accuracy {
  const correct = attempts.filter((a) => a.correct).length;
  return {
    answered: attempts.length,
    correct,
    percent:
      attempts.length >= MIN_ANSWERS_FOR_PERCENT
        ? Math.round((correct / attempts.length) * 100)
        : null,
  };
}

export function last7Days(
  attempts: Attempt[],
  now: Date = new Date(),
): { key: string; weekday: string; count: number }[] {
  const out: { key: string; weekday: string; count: number }[] = [];
  for (let i = 6; i >= 0; i -= 1) {
    const d = new Date(now.getFullYear(), now.getMonth(), now.getDate() - i);
    const key = dayKey(d);
    out.push({
      key,
      weekday: d.toLocaleDateString('en-IN', { weekday: 'short' }),
      count: attempts.filter((a) => dayKey(new Date(a.at)) === key).length,
    });
  }
  return out;
}

export function sectionId(documentTitle: string, clauseRef: string): string {
  return `${documentTitle}::${clauseRef}`;
}

export interface SectionStat {
  answered: number;
  correct: number;
}

export function sectionStats(attempts: Attempt[]): Map<string, SectionStat> {
  const map = new Map<string, SectionStat>();
  for (const a of attempts) {
    const id = sectionId(a.documentTitle, a.clauseRef);
    const stat = map.get(id) ?? { answered: 0, correct: 0 };
    stat.answered += 1;
    stat.correct += a.correct ? 1 : 0;
    map.set(id, stat);
  }
  return map;
}

export function weakestSections(
  attempts: Attempt[],
  minAnswers = 2,
  limit = 3,
): { id: string; documentTitle: string; clauseRef: string; answered: number; percent: number }[] {
  const meta = new Map<string, { documentTitle: string; clauseRef: string }>();
  attempts.forEach((a) =>
    meta.set(sectionId(a.documentTitle, a.clauseRef), {
      documentTitle: a.documentTitle,
      clauseRef: a.clauseRef,
    }),
  );
  return [...sectionStats(attempts).entries()]
    .filter(([, s]) => s.answered >= minAnswers)
    .map(([id, s]) => ({
      id,
      ...meta.get(id)!,
      answered: s.answered,
      percent: Math.round((s.correct / s.answered) * 100),
    }))
    .filter((s) => s.percent < 100)
    .sort((a, b) => a.percent - b.percent || b.answered - a.answered)
    .slice(0, limit);
}

/** Questions whose most recent attempt was wrong (the "mistake notebook"). */
export function latestWrongIds(attempts: Attempt[]): number[] {
  const latest = new Map<number, boolean>();
  attempts.forEach((a) => latest.set(a.questionId, a.correct));
  return [...latest.entries()].filter(([, correct]) => !correct).map(([id]) => id);
}

export function matchesTrack(question: StudentQuestionDto, track: ExamTrack | ''): boolean {
  return track === '' || question.tracks.includes(track);
}
