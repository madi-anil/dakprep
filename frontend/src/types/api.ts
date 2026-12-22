export type ExamTrack = 'MTS' | 'POSTMAN_MG' | 'PA_SA';

export type LanguageEnum = 'EN' | 'HI' | 'TE' | 'MR';

export type LanguageQueryCode = 'en' | 'hi' | 'te' | 'mr';

export type ReadingLevel = 'SIMPLE' | 'STANDARD' | 'ADVANCED';

export type OptionLabel = 'A' | 'B' | 'C' | 'D';

export type QuestionStatus =
  | 'DRAFT'
  | 'VERIFIED'
  | 'REJECTED'
  | 'NEEDS_REVERIFICATION';

export type ReportStatus = 'OPEN' | 'REVIEWED' | 'RESOLVED' | 'DISMISSED';

export interface ApiError {
  timestamp: string;
  status: number;
  error: string;
  message: string;
  path: string;
}

export interface HealthResponse {
  status: 'UP' | 'DOWN' | string;
  database: {
    status: 'UP' | 'DOWN' | string;
    name: string | null;
  };
  pgvector: {
    status: 'UP' | 'DOWN' | string;
    version: string | null;
  };
  aiProvider: string;
}

export interface StudentOptionDto {
  label: OptionLabel;
  text: string;
  explanation: string;
}

export interface StudentCitationDto {
  documentTitle: string;
  clauseRef: string;
  pageNumber: number;
  officialUrl: string;
}

export interface StudentQuestionDto {
  id: number;
  tracks: ExamTrack[];
  circle: string | null;
  language: string;
  difficultyLevel: number;
  readingLevel: ReadingLevel;
  stem: string;
  correctOption: OptionLabel;
  options: StudentOptionDto[];
  citation: StudentCitationDto;
}

export interface PracticeFilters {
  track?: ExamTrack | '';
  circle?: string;
  language?: LanguageQueryCode | '';
  difficultyLevel?: number | '';
  readingLevel?: ReadingLevel | '';
}

export interface ReportQuestionRequest {
  reporterEmail: string;
  reason: string;
}

export interface ReportQuestionResponse {
  reportId: number;
  questionId: number;
  status: ReportStatus;
  createdAt: string;
}

export interface DraftMcqRequest {
  topic: string;
  tracks: ExamTrack[];
  circle?: string;
  language: LanguageEnum;
  difficultyLevel: number;
  readingLevel: ReadingLevel;
  ruleId?: number;
  topK?: number;
}

export interface DraftOptionDto {
  label: OptionLabel;
  text: string;
  isCorrect: boolean;
  explanation: string;
}

export interface DraftMcqResponse {
  questionId: number;
  ruleId: number | null;
  status: QuestionStatus;
  tracks: ExamTrack[];
  circle: string | null;
  language: string;
  difficultyLevel: number;
  readingLevel: ReadingLevel;
  stem: string;
  options: DraftOptionDto[];
  citationDoc: string;
  citationClause: string;
  citationPage: number;
  citationUrl: string;
  retrievedChunkIds: number[];
  modelProvider: string;
  promptVersion: string;
}

export interface CsvImportResult {
  totalRows: number;
  verifiedCount: number;
  rejectedCount: number;
  draftCount: number;
  errors: string[];
}

export const EXAM_TRACK_LABELS: Record<ExamTrack, string> = {
  MTS: 'MTS',
  POSTMAN_MG: 'Postman / MG',
  PA_SA: 'PA / SA',
};

export const READING_LEVEL_LABELS: Record<ReadingLevel, string> = {
  SIMPLE: 'Simple',
  STANDARD: 'Standard',
  ADVANCED: 'Advanced',
};

export const DIFFICULTY_LABELS: Record<number, string> = {
  1: 'Level 1 — Direct rule',
  2: 'Level 2 — Applied / exception',
  3: 'Level 3 — Multi-clause / edge case',
};

export interface LanguageOption {
  code: LanguageQueryCode;
  enumName: LanguageEnum;
  label: string;
  nativeLabel: string;
  enabled: boolean;
  disabledReason?: string;
}

export const LANGUAGE_OPTIONS: LanguageOption[] = [
  { code: 'en', enumName: 'EN', label: 'English', nativeLabel: 'English', enabled: true },
  { code: 'hi', enumName: 'HI', label: 'Hindi', nativeLabel: 'हिन्दी', enabled: true },
  {
    code: 'te',
    enumName: 'TE',
    label: 'Telugu',
    nativeLabel: 'తెలుగు',
    enabled: false,
    disabledReason: 'Unlocks after native review',
  },
  {
    code: 'mr',
    enumName: 'MR',
    label: 'Marathi',
    nativeLabel: 'मराठी',
    enabled: false,
    disabledReason: 'Unlocks after native review',
  },
];
