import { describe, expect, it } from 'vitest';
import {
  accuracy,
  dayKey,
  latestWrongIds,
  streakDays,
  todayCount,
  weakestSections,
  type Attempt,
} from '../lib/progress';

function at(day: string, over: Partial<Attempt> = {}): Attempt {
  return {
    questionId: 1,
    selected: 'A',
    correct: true,
    at: new Date(`${day}T10:00:00`).toISOString(),
    difficulty: 1,
    documentTitle: 'Doc',
    clauseRef: 'Clause 1',
    ...over,
  };
}

const NOW = new Date('2026-12-22T18:00:00');

describe('progress helpers', () => {
  it('uses the local calendar day as the key', () => {
    expect(dayKey(new Date(2026, 0, 5))).toBe('2026-01-05');
  });

  it('counts only today’s answers toward the daily goal', () => {
    const list = [at('2026-12-22'), at('2026-12-22'), at('2026-12-21')];
    expect(todayCount(list, NOW)).toBe(2);
  });

  it('counts consecutive days, and keeps yesterday’s streak alive until the student studies today', () => {
    expect(streakDays([at('2026-12-22'), at('2026-12-21'), at('2026-12-20')], NOW)).toBe(3);
    expect(streakDays([at('2026-12-21'), at('2026-12-20')], NOW)).toBe(2);
    expect(streakDays([at('2026-12-19')], NOW)).toBe(0);
    expect(streakDays([], NOW)).toBe(0);
  });

  it('hides the accuracy percentage until there are enough answers', () => {
    const four = Array.from({ length: 4 }, () => at('2026-12-22'));
    expect(accuracy(four).percent).toBeNull();
    const five = [...four, at('2026-12-22', { correct: false })];
    expect(accuracy(five)).toEqual({ answered: 5, correct: 4, percent: 80 });
  });

  it('puts a question in the mistake notebook only while its latest attempt is wrong', () => {
    const list = [
      at('2026-12-20', { questionId: 1, correct: false }),
      at('2026-12-21', { questionId: 1, correct: true }),
      at('2026-12-21', { questionId: 2, correct: false }),
    ];
    expect(latestWrongIds(list)).toEqual([2]);
  });

  it('ranks the weakest sections and ignores thin or perfect ones', () => {
    const list = [
      at('2026-12-22', { clauseRef: 'A', correct: false }),
      at('2026-12-22', { clauseRef: 'A', correct: false }),
      at('2026-12-22', { clauseRef: 'B', correct: true }),
      at('2026-12-22', { clauseRef: 'B', correct: true }),
      at('2026-12-22', { clauseRef: 'C', correct: false }),
    ];
    const weak = weakestSections(list);
    expect(weak.map((s) => s.clauseRef)).toEqual(['A']);
    expect(weak[0].percent).toBe(0);
  });
});
