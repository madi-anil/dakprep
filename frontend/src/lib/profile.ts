import { createLocalStore, useLocalStore } from './localStore';
import type { ExamTrack, ReadingLevel } from '../types/api';

export type PracticeLanguage = 'en' | 'hi';

export interface Profile {
  /** Any combination of 1-3 exams; empty until the student chooses. */
  tracks: ExamTrack[];
  /** Free text exactly as written in the student's notification. */
  circle: string;
  language: PracticeLanguage;
  readingLevel: ReadingLevel;
  dailyGoal: number;
  /** Optional, YYYY-MM-DD, entered by the student. */
  examDate: string;
}

export const DEFAULT_PROFILE: Profile = {
  tracks: [],
  circle: '',
  language: 'en',
  readingLevel: 'STANDARD',
  dailyGoal: 10,
  examDate: '',
};

const TRACKS: ExamTrack[] = ['MTS', 'POSTMAN_MG', 'PA_SA'];
const LEVELS: ReadingLevel[] = ['SIMPLE', 'STANDARD', 'ADVANCED'];

export function sanitizeProfile(raw: unknown): Profile {
  if (typeof raw !== 'object' || raw === null) {
    return DEFAULT_PROFILE;
  }
  const r = raw as Record<string, unknown>;
  const tracks = Array.isArray(r.tracks)
    ? TRACKS.filter((t) => (r.tracks as unknown[]).includes(t))
    : [];
  const goal = Number(r.dailyGoal);
  return {
    tracks,
    circle: typeof r.circle === 'string' ? r.circle.trim().slice(0, 60) : '',
    language: r.language === 'hi' ? 'hi' : 'en',
    readingLevel: LEVELS.includes(r.readingLevel as ReadingLevel)
      ? (r.readingLevel as ReadingLevel)
      : 'STANDARD',
    dailyGoal: Number.isInteger(goal) && goal >= 1 && goal <= 100 ? goal : 10,
    examDate:
      typeof r.examDate === 'string' && /^\d{4}-\d{2}-\d{2}$/.test(r.examDate) ? r.examDate : '',
  };
}

export const profileStore = createLocalStore<Profile>(
  'dakprep.profile.v1',
  DEFAULT_PROFILE,
  sanitizeProfile,
);

export function useProfile(): [Profile, (patch: Partial<Profile>) => void] {
  const profile = useLocalStore(profileStore);
  return [profile, (patch) => profileStore.set((prev) => sanitizeProfile({ ...prev, ...patch }))];
}

/** Whole days from `now` (local) to an exam date; negative if the date has passed. */
export function daysUntil(examDate: string, now: Date = new Date()): number | null {
  if (!examDate) {
    return null;
  }
  const [y, m, d] = examDate.split('-').map(Number);
  const target = new Date(y, m - 1, d);
  const today = new Date(now.getFullYear(), now.getMonth(), now.getDate());
  return Math.round((target.getTime() - today.getTime()) / 86_400_000);
}
