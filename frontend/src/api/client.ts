import type {
  ApiError,
  CsvImportResult,
  DraftMcqRequest,
  DraftMcqResponse,
  HealthResponse,
  PracticeFilters,
  QuestionStatus,
  ReportQuestionRequest,
  ReportQuestionResponse,
  StudentQuestionDto,
} from '../types/api';

export class ApiRequestError extends Error {
  readonly status: number;
  readonly apiError?: ApiError;

  constructor(message: string, status: number, apiError?: ApiError) {
    super(message);
    this.name = 'ApiRequestError';
    this.status = status;
    this.apiError = apiError;
  }
}

async function parseJsonSafely<T>(response: Response): Promise<T | null> {
  const contentType = response.headers.get('content-type') ?? '';
  if (!contentType.includes('application/json')) {
    return null;
  }
  try {
    return (await response.json()) as T;
  } catch {
    return null;
  }
}

async function toRequestError(response: Response, fallback: string): Promise<ApiRequestError> {
  const body = await parseJsonSafely<ApiError>(response);
  if (body?.message) {
    return new ApiRequestError(body.message, response.status, body);
  }
  return new ApiRequestError(fallback, response.status);
}

/**
 * Explicitly projects only the student-safe fields defined on StudentQuestionDto
 * so raw chunk text, chunk IDs, or checker metadata can never enter student state.
 */
function pickStudentQuestion(raw: StudentQuestionDto): StudentQuestionDto {
  return {
    id: raw.id,
    tracks: Array.isArray(raw.tracks) ? [...raw.tracks] : [],
    circle: raw.circle ?? null,
    language: raw.language,
    difficultyLevel: raw.difficultyLevel,
    readingLevel: raw.readingLevel,
    stem: raw.stem,
    correctOption: raw.correctOption,
    options: Array.isArray(raw.options)
      ? raw.options.map((opt) => ({
          label: opt.label,
          text: opt.text,
          explanation: opt.explanation,
        }))
      : [],
    citation: {
      documentTitle: raw.citation.documentTitle,
      clauseRef: raw.citation.clauseRef,
      pageNumber: raw.citation.pageNumber,
      officialUrl: raw.citation.officialUrl,
    },
  };
}

export async function fetchHealth(signal?: AbortSignal): Promise<HealthResponse> {
  const response = await fetch('/api/health', {
    method: 'GET',
    headers: { Accept: 'application/json' },
    signal,
  });

  const body = await parseJsonSafely<HealthResponse>(response);
  if (body && typeof body.status === 'string' && body.database && body.pgvector) {
    return body;
  }

  throw await toRequestError(response, 'Backend offline (start Spring Boot on :8080)');
}

export async function fetchPracticeQuestions(
  filters: PracticeFilters = {},
  signal?: AbortSignal,
): Promise<StudentQuestionDto[]> {
  const params = new URLSearchParams();
  if (filters.track) {
    params.set('track', filters.track);
  }
  if (filters.circle && filters.circle.trim().length > 0) {
    params.set('circle', filters.circle.trim());
  }
  if (filters.language) {
    params.set('language', filters.language);
  }
  if (filters.difficultyLevel) {
    params.set('difficultyLevel', String(filters.difficultyLevel));
  }
  if (filters.readingLevel) {
    params.set('readingLevel', filters.readingLevel);
  }

  const query = params.toString();
  const url = query ? `/api/questions/practice?${query}` : '/api/questions/practice';

  const response = await fetch(url, {
    method: 'GET',
    headers: { Accept: 'application/json' },
    signal,
  });

  if (!response.ok) {
    throw await toRequestError(response, 'Could not load verified practice questions.');
  }

  const data = (await response.json()) as StudentQuestionDto[];
  return Array.isArray(data) ? data.map(pickStudentQuestion) : [];
}

export async function reportQuestion(
  questionId: number,
  payload: ReportQuestionRequest,
): Promise<ReportQuestionResponse> {
  const response = await fetch(`/api/questions/${questionId}/report`, {
    method: 'POST',
    headers: {
      'Content-Type': 'application/json',
      Accept: 'application/json',
    },
    body: JSON.stringify(payload),
  });

  if (!response.ok) {
    throw await toRequestError(response, 'Failed to submit report.');
  }

  return (await response.json()) as ReportQuestionResponse;
}

export async function generateDraft(payload: DraftMcqRequest): Promise<DraftMcqResponse> {
  const body: DraftMcqRequest = {
    topic: payload.topic.trim(),
    tracks: payload.tracks,
    language: payload.language,
    difficultyLevel: payload.difficultyLevel,
    readingLevel: payload.readingLevel,
    topK: payload.topK ?? 5,
    ...(payload.circle && payload.circle.trim().length > 0 ? { circle: payload.circle.trim() } : {}),
    ...(payload.ruleId !== undefined && !Number.isNaN(payload.ruleId) ? { ruleId: payload.ruleId } : {}),
  };

  const response = await fetch('/api/dev/questions/draft', {
    method: 'POST',
    headers: {
      'Content-Type': 'application/json',
      Accept: 'application/json',
    },
    body: JSON.stringify(body),
  });

  if (!response.ok) {
    throw await toRequestError(response, 'Failed to generate grounded draft.');
  }

  return (await response.json()) as DraftMcqResponse;
}

export async function exportReviewCsv(status: QuestionStatus = 'DRAFT'): Promise<Blob> {
  const response = await fetch(`/api/dev/review/export-csv?status=${encodeURIComponent(status)}`, {
    method: 'GET',
    headers: { Accept: 'text/csv;charset=UTF-8' },
  });

  if (!response.ok) {
    throw await toRequestError(response, 'Failed to export review CSV.');
  }

  return response.blob();
}

export async function importReviewCsv(file: File): Promise<CsvImportResult> {
  const formData = new FormData();
  formData.append('file', file);

  const response = await fetch('/api/dev/review/import-csv', {
    method: 'POST',
    headers: { Accept: 'application/json' },
    body: formData,
  });

  if (!response.ok) {
    throw await toRequestError(response, 'Failed to import reviewed CSV.');
  }

  return (await response.json()) as CsvImportResult;
}
