import { useState, type ChangeEvent, type FormEvent } from 'react';
import {
  exportReviewCsv,
  generateDraft,
  importReviewCsv,
} from '../api/client';
import {
  DIFFICULTY_LABELS,
  EXAM_TRACK_LABELS,
  LANGUAGE_OPTIONS,
  READING_LEVEL_LABELS,
  type CsvImportResult,
  type DraftMcqResponse,
  type ExamTrack,
  type LanguageEnum,
  type ReadingLevel,
} from '../types/api';
import './DevWorkbenchView.css';

const ALL_TRACKS: ExamTrack[] = ['MTS', 'POSTMAN_MG', 'PA_SA'];

export function DevWorkbenchView() {
  // Draft generator state
  const [topic, setTopic] = useState('');
  const [tracks, setTracks] = useState<ExamTrack[]>(['MTS', 'POSTMAN_MG']);
  const [circle, setCircle] = useState('');
  const [language, setLanguage] = useState<LanguageEnum>('EN');
  const [difficultyLevel, setDifficultyLevel] = useState<number>(1);
  const [readingLevel, setReadingLevel] = useState<ReadingLevel>('SIMPLE');
  const [topK, setTopK] = useState<number>(5);
  const [ruleId, setRuleId] = useState('');

  const [draftLoading, setDraftLoading] = useState(false);
  const [draftError, setDraftError] = useState<string | null>(null);
  const [draftResult, setDraftResult] = useState<DraftMcqResponse | null>(null);

  // CSV export state
  const [exportLoading, setExportLoading] = useState(false);
  const [exportError, setExportError] = useState<string | null>(null);
  const [exportSuccess, setExportSuccess] = useState<string | null>(null);

  // CSV import state
  const [selectedFile, setSelectedFile] = useState<File | null>(null);
  const [importLoading, setImportLoading] = useState(false);
  const [importError, setImportError] = useState<string | null>(null);
  const [importResult, setImportResult] = useState<CsvImportResult | null>(null);

  function toggleTrack(track: ExamTrack) {
    setTracks((prev) =>
      prev.includes(track) ? prev.filter((t) => t !== track) : [...prev, track],
    );
  }

  async function handleGenerateDraft(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    setDraftError(null);
    setDraftResult(null);

    if (!topic.trim()) {
      setDraftError('Please enter a topic grounded in cbs2026 Part-I.pdf.');
      return;
    }
    if (tracks.length === 0) {
      setDraftError('Select at least one exam track.');
      return;
    }

    const parsedRuleId = ruleId.trim() ? Number(ruleId.trim()) : undefined;
    if (parsedRuleId !== undefined && (!Number.isInteger(parsedRuleId) || parsedRuleId <= 0)) {
      setDraftError('Rule ID must be a positive integer when provided.');
      return;
    }

    setDraftLoading(true);
    try {
      const response = await generateDraft({
        topic,
        tracks,
        circle: circle.trim() || undefined,
        language,
        difficultyLevel,
        readingLevel,
        topK,
        ruleId: parsedRuleId,
      });
      setDraftResult(response);
    } catch (err) {
      setDraftError(err instanceof Error ? err.message : 'Failed to generate grounded draft.');
    } finally {
      setDraftLoading(false);
    }
  }

  async function handleExportCsv() {
    setExportError(null);
    setExportSuccess(null);
    setExportLoading(true);
    try {
      const blob = await exportReviewCsv('DRAFT');
      const url = URL.createObjectURL(blob);
      const anchor = document.createElement('a');
      anchor.href = url;
      anchor.download = 'checker_review_template.csv';
      document.body.appendChild(anchor);
      anchor.click();
      anchor.remove();
      URL.revokeObjectURL(url);
      setExportSuccess(
        'Downloaded checker_review_template.csv (UTF-8 with BOM). Import it into Google Sheets to keep Hindi Devanagari intact.',
      );
    } catch (err) {
      setExportError(err instanceof Error ? err.message : 'Failed to export review CSV.');
    } finally {
      setExportLoading(false);
    }
  }

  function handleFileChange(event: ChangeEvent<HTMLInputElement>) {
    setImportError(null);
    setImportResult(null);
    const file = event.target.files?.[0] ?? null;
    setSelectedFile(file);
  }

  async function handleImportCsv(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    setImportError(null);
    setImportResult(null);

    if (!selectedFile) {
      setImportError('Choose a reviewed .csv file first.');
      return;
    }

    setImportLoading(true);
    try {
      const result = await importReviewCsv(selectedFile);
      setImportResult(result);
    } catch (err) {
      setImportError(err instanceof Error ? err.message : 'Failed to import reviewed CSV.');
    } finally {
      setImportLoading(false);
    }
  }

  return (
    <section
      id="panel-workbench"
      role="tabpanel"
      aria-labelledby="tab-workbench"
      className="workbench-view"
    >
      <div className="alert alert-warning" role="note">
        <strong>DEV ONLY — Internal Checker Workbench.</strong> Generated drafts remain in{' '}
        <span className="mono">DRAFT</span> status and never appear in Student Practice until two distinct checkers approve all 4 options and quote the official clause.
      </div>

      {/* 1. Generate Grounded Draft */}
      <section className="card workbench-section" aria-labelledby="draft-heading">
        <div className="section-header">
          <div>
            <h2 id="draft-heading">1. Generate Grounded Draft</h2>
            <p className="section-desc">
              Calls <span className="mono">POST /api/dev/questions/draft</span> using embedded chunks from <span className="mono">cbs2026 Part-I.pdf</span>.
            </p>
          </div>
          <span className="badge badge-indigo">Source: cbs2026 Part-I.pdf</span>
        </div>

        <form onSubmit={(e) => void handleGenerateDraft(e)} className="workbench-form" noValidate>
          <div className="field">
            <label htmlFor="draft-topic">Topic</label>
            <input
              id="draft-topic"
              type="text"
              value={topic}
              onChange={(e) => setTopic(e.target.value)}
              placeholder="e.g., Nomination rules in Post Office Savings Bank accounts"
              required
            />
          </div>

          <div className="field">
            <span className="field-hint" style={{ fontWeight: 600, color: 'var(--text-muted)', fontSize: '0.82rem' }}>
              Exam Track(s)
            </span>
            <div className="checkbox-row">
              {ALL_TRACKS.map((t) => (
                <label key={t} className="checkbox-label">
                  <input
                    type="checkbox"
                    checked={tracks.includes(t)}
                    onChange={() => toggleTrack(t)}
                  />
                  {EXAM_TRACK_LABELS[t]}
                </label>
              ))}
            </div>
          </div>

          <div className="form-grid form-grid-3">
            <div className="field">
              <label htmlFor="draft-language">Language</label>
              <select
                id="draft-language"
                value={language}
                onChange={(e) => setLanguage(e.target.value as LanguageEnum)}
              >
                {LANGUAGE_OPTIONS.map((lang) => (
                  <option
                    key={lang.enumName}
                    value={lang.enumName}
                    disabled={!lang.enabled}
                  >
                    {lang.label}
                    {!lang.enabled && lang.disabledReason ? ` — ${lang.disabledReason}` : ''}
                  </option>
                ))}
              </select>
            </div>

            <div className="field">
              <label htmlFor="draft-difficulty">Difficulty Level (1–3)</label>
              <select
                id="draft-difficulty"
                value={String(difficultyLevel)}
                onChange={(e) => setDifficultyLevel(Number(e.target.value))}
              >
                {[1, 2, 3].map((lvl) => (
                  <option key={lvl} value={lvl}>
                    {DIFFICULTY_LABELS[lvl]}
                  </option>
                ))}
              </select>
            </div>

            <div className="field">
              <label htmlFor="draft-reading">Reading Level</label>
              <select
                id="draft-reading"
                value={readingLevel}
                onChange={(e) => setReadingLevel(e.target.value as ReadingLevel)}
              >
                {(Object.keys(READING_LEVEL_LABELS) as ReadingLevel[]).map((lvl) => (
                  <option key={lvl} value={lvl}>
                    {READING_LEVEL_LABELS[lvl]}
                  </option>
                ))}
              </select>
            </div>
          </div>

          <div className="form-grid form-grid-3">
            <div className="field">
              <label htmlFor="draft-circle">Circle (optional)</label>
              <input
                id="draft-circle"
                type="text"
                value={circle}
                onChange={(e) => setCircle(e.target.value)}
                placeholder="Leave blank for all circles"
              />
            </div>

            <div className="field">
              <label htmlFor="draft-topk">Top-K chunks (1–10)</label>
              <input
                id="draft-topk"
                type="number"
                min={1}
                max={10}
                value={topK}
                onChange={(e) => setTopK(Number(e.target.value) || 5)}
              />
            </div>

            <div className="field">
              <label htmlFor="draft-ruleid">Rule ID (optional)</label>
              <input
                id="draft-ruleid"
                type="number"
                min={1}
                value={ruleId}
                onChange={(e) => setRuleId(e.target.value)}
                placeholder="e.g., 1"
              />
            </div>
          </div>

          {draftError && (
            <div className="alert alert-danger" role="alert">
              {draftError}
            </div>
          )}

          <div>
            <button
              type="submit"
              className="btn btn-primary"
              disabled={draftLoading}
            >
              {draftLoading ? 'Generating draft…' : 'Generate Grounded Draft'}
            </button>
          </div>
        </form>

        {draftResult && (
          <div
            className={`draft-preview${draftResult.language.toLowerCase() === 'hi' ? ' lang-hi' : ''}`}
            lang={draftResult.language.toLowerCase() === 'hi' ? 'hi' : 'en'}
            role="status"
          >
            <div className="draft-preview-header">
              <strong>Generated Draft #{draftResult.questionId}</strong>
              <div className="draft-meta-row">
                <span className="badge badge-warning">{draftResult.status}</span>
                <span className="badge badge-indigo">L{draftResult.difficultyLevel}</span>
                <span className="badge badge-neutral">
                  {READING_LEVEL_LABELS[draftResult.readingLevel]}
                </span>
                <span className="badge badge-neutral">{draftResult.modelProvider}</span>
              </div>
            </div>

            <p><strong>{draftResult.stem}</strong></p>

            <ul className="draft-options">
              {draftResult.options.map((opt) => (
                <li
                  key={opt.label}
                  className={`draft-option${opt.isCorrect ? ' is-correct' : ''}`}
                >
                  <div>
                    <strong>{opt.label}.</strong> {opt.text}{' '}
                    {opt.isCorrect && <span className="badge badge-success">Correct</span>}
                  </div>
                  <p className="draft-option-explanation">{opt.explanation}</p>
                </li>
              ))}
            </ul>

            <div className="draft-meta-row">
              <span>
                <strong>Citation:</strong> {draftResult.citationDoc} · {draftResult.citationClause} · Page {draftResult.citationPage}
              </span>
              <span className="mono">
                prompt={draftResult.promptVersion}
              </span>
              <span className="mono">
                chunkIds=[{draftResult.retrievedChunkIds.join(', ')}]
              </span>
            </div>
          </div>
        )}
      </section>

      {/* 2. Export Review CSV */}
      <section className="card workbench-section" aria-labelledby="export-heading">
        <div className="section-header">
          <div>
            <h2 id="export-heading">2. Export Review CSV</h2>
            <p className="section-desc">
              Downloads UTF-8-BOM <span className="mono">checker_review_template.csv</span> from{' '}
              <span className="mono">GET /api/dev/review/export-csv?status=DRAFT</span>. Always import into Google Sheets for Devanagari Hindi.
            </p>
          </div>
        </div>

        <div className="csv-actions-row">
          <button
            type="button"
            className="btn btn-secondary"
            onClick={() => void handleExportCsv()}
            disabled={exportLoading}
          >
            {exportLoading ? 'Exporting…' : 'Export DRAFT Review CSV'}
          </button>
        </div>

        {exportSuccess && (
          <div className="alert alert-success" role="status">
            {exportSuccess}
          </div>
        )}

        {exportError && (
          <div className="alert alert-danger" role="alert">
            {exportError}
          </div>
        )}
      </section>

      {/* 3. Import Reviewed CSV */}
      <section className="card workbench-section" aria-labelledby="import-heading">
        <div className="section-header">
          <div>
            <h2 id="import-heading">3. Import Reviewed CSV</h2>
            <p className="section-desc">
              Uploads a reviewed <span className="mono">.csv</span> file to{' '}
              <span className="mono">POST /api/dev/review/import-csv</span> and enforces distinct checkers (<span className="mono">checker_1 &lt;&gt; checker_2</span>).
            </p>
          </div>
        </div>

        <form onSubmit={(e) => void handleImportCsv(e)} className="workbench-form" noValidate>
          <div className="field">
            <label htmlFor="csv-upload-input">Reviewed CSV file (.csv)</label>
            <input
              id="csv-upload-input"
              type="file"
              accept=".csv,text/csv"
              onChange={handleFileChange}
            />
          </div>

          <div className="csv-actions-row">
            <button
              type="submit"
              className="btn btn-primary"
              disabled={importLoading || !selectedFile}
            >
              {importLoading ? 'Importing…' : 'Upload & Import CSV'}
            </button>
            {selectedFile && (
              <span className="field-hint">Selected: {selectedFile.name}</span>
            )}
          </div>
        </form>

        {importError && (
          <div className="alert alert-danger" role="alert">
            <strong>CSV import failed:</strong> {importError}
          </div>
        )}

        {importResult && (
          <div role="status" aria-live="polite" style={{ display: 'flex', flexDirection: 'column', gap: '0.75rem' }}>
            <div className="import-summary-grid">
              <div className="stat-tile">
                <div className="stat-label">Total Rows</div>
                <div className="stat-value">{importResult.totalRows}</div>
              </div>
              <div className="stat-tile">
                <div className="stat-label">Verified</div>
                <div className="stat-value is-verified">{importResult.verifiedCount}</div>
              </div>
              <div className="stat-tile">
                <div className="stat-label">Rejected</div>
                <div className="stat-value is-rejected">{importResult.rejectedCount}</div>
              </div>
              <div className="stat-tile">
                <div className="stat-label">Draft</div>
                <div className="stat-value is-draft">{importResult.draftCount}</div>
              </div>
            </div>

            {importResult.errors.length > 0 && (
              <div className="alert alert-danger" role="alert">
                <strong>Validation errors ({importResult.errors.length}):</strong>
                <ul className="error-list">
                  {importResult.errors.map((errMsg, idx) => (
                    <li key={`${idx}-${errMsg}`}>{errMsg}</li>
                  ))}
                </ul>
              </div>
            )}

            {importResult.errors.length === 0 && (
              <div className="alert alert-success">
                Import completed cleanly with 0 validation errors.
              </div>
            )}
          </div>
        )}
      </section>
    </section>
  );
}
