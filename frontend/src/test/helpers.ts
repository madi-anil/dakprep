import { vi } from 'vitest';
import { resetQuestionBankCache } from '../lib/questionBank';
import { profileStore } from '../lib/profile';
import { attemptStore, bookmarkStore } from '../lib/progress';
import type { StudentQuestionDto } from '../types/api';

export function jsonResponse(body: unknown, status = 200): Response {
  return new Response(JSON.stringify(body), {
    status,
    headers: { 'Content-Type': 'application/json' },
  });
}

export function resetAppState() {
  window.localStorage.clear();
  profileStore.reset();
  attemptStore.reset();
  bookmarkStore.reset();
  resetQuestionBankCache();
  window.location.hash = '';
  vi.restoreAllMocks();
}

export function makeQuestion(overrides: Partial<StudentQuestionDto> = {}): StudentQuestionDto {
  return {
    id: 1,
    tracks: ['MTS', 'POSTMAN_MG'],
    circle: null,
    language: 'en',
    difficultyLevel: 1,
    readingLevel: 'SIMPLE',
    stem: 'What is the minimum balance rule?',
    correctOption: 'B',
    options: [
      { label: 'A', text: 'Option A text', explanation: 'Why A is wrong' },
      { label: 'B', text: 'Option B text', explanation: 'Why B is right' },
      { label: 'C', text: 'Option C text', explanation: 'Why C is wrong' },
      { label: 'D', text: 'Option D text', explanation: 'Why D is wrong' },
    ],
    citation: {
      documentTitle: 'POSB CBS Manual 2026 Part-I',
      clauseRef: 'Chapter 4 — Opening accounts',
      pageNumber: 42,
      officialUrl: 'https://www.indiapost.gov.in/example.pdf',
    },
    ...overrides,
  };
}

/** Server rows include fields a student must never receive; the client must drop them. */
export function withServerOnlyFields(q: StudentQuestionDto) {
  return { ...q, chunkText: 'SECRET_RAW_CHUNK_TEXT', retrievedChunkIds: [7, 8], checker1: 'Ravi' };
}
