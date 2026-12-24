import { useCallback, useEffect, useState } from 'react';
import { fetchPracticeQuestions } from '../api/client';
import type { StudentQuestionDto } from '../types/api';
import { sectionId } from './progress';

let cache: Promise<StudentQuestionDto[]> | null = null;

export function resetQuestionBankCache() {
  cache = null;
}

function load(force: boolean): Promise<StudentQuestionDto[]> {
  if (force || cache === null) {
    const request = fetchPracticeQuestions({});
    cache = request;
    request.catch(() => {
      if (cache === request) {
        cache = null;
      }
    });
  }
  return cache;
}

export type QuestionBank =
  | { status: 'loading'; questions: StudentQuestionDto[]; error: null; reload: () => void }
  | { status: 'ready'; questions: StudentQuestionDto[]; error: null; reload: () => void }
  | { status: 'error'; questions: StudentQuestionDto[]; error: string; reload: () => void };

/** All VERIFIED questions the server will give a student, fetched once per session. */
export function useQuestionBank(): QuestionBank {
  const [state, setState] = useState<{
    status: 'loading' | 'ready' | 'error';
    questions: StudentQuestionDto[];
    error: string | null;
  }>({ status: 'loading', questions: [], error: null });

  const run = useCallback((force: boolean) => {
    let cancelled = false;
    setState((prev) => ({ ...prev, status: 'loading', error: null }));
    load(force)
      .then((questions) => {
        if (!cancelled) setState({ status: 'ready', questions, error: null });
      })
      .catch((err: unknown) => {
        if (!cancelled) {
          setState({
            status: 'error',
            questions: [],
            error: err instanceof Error ? err.message : 'Could not load verified practice questions.',
          });
        }
      });
    return () => {
      cancelled = true;
    };
  }, []);

  useEffect(() => run(false), [run]);

  return { ...state, reload: () => void run(true) } as QuestionBank;
}

export interface ClauseGroup {
  id: string;
  clauseRef: string;
  pageNumber: number;
  questionIds: number[];
}

export interface DocumentGroup {
  documentTitle: string;
  clauses: ClauseGroup[];
}

/**
 * Section-wise structure built ONLY from what each verified question cites
 * (document -> clause). No syllabus is invented: it grows as verified questions are added.
 */
export function groupSections(questions: StudentQuestionDto[]): DocumentGroup[] {
  const docs = new Map<string, Map<string, ClauseGroup>>();
  for (const q of questions) {
    const { documentTitle, clauseRef, pageNumber } = q.citation;
    const clauses = docs.get(documentTitle) ?? new Map<string, ClauseGroup>();
    const id = sectionId(documentTitle, clauseRef);
    const group = clauses.get(id) ?? { id, clauseRef, pageNumber, questionIds: [] };
    group.questionIds.push(q.id);
    group.pageNumber = Math.min(group.pageNumber, pageNumber);
    clauses.set(id, group);
    docs.set(documentTitle, clauses);
  }
  return [...docs.entries()]
    .sort(([a], [b]) => a.localeCompare(b))
    .map(([documentTitle, clauses]) => ({
      documentTitle,
      clauses: [...clauses.values()].sort(
        (a, b) => a.pageNumber - b.pageNumber || a.clauseRef.localeCompare(b.clauseRef, undefined, { numeric: true }),
      ),
    }));
}
