import { useState } from 'react';
import {
  EXAM_TRACK_LABELS,
  READING_LEVEL_LABELS,
  type OptionLabel,
  type StudentQuestionDto,
} from '../types/api';
import { ReportForm } from './ReportForm';
import './QuestionCard.css';

interface QuestionCardProps {
  question: StudentQuestionDto;
  bookmarked: boolean;
  isLast: boolean;
  onAnswer?: (selected: OptionLabel) => void;
  onToggleBookmark: () => void;
  onNext: () => void;
}

export function QuestionCard({
  question,
  bookmarked,
  isLast,
  onAnswer,
  onToggleBookmark,
  onNext,
}: QuestionCardProps) {
  const [selected, setSelected] = useState<OptionLabel | null>(null);
  const [showReport, setShowReport] = useState(false);

  const answered = selected !== null;
  const isHindi = question.language.toLowerCase() === 'hi';
  const isCorrect = selected === question.correctOption;

  function choose(label: OptionLabel) {
    if (answered) {
      return; // the first answer is final, so progress numbers stay honest
    }
    setSelected(label);
    onAnswer?.(label);
  }

  return (
    <article className={`card question-card${isHindi ? ' lang-hi' : ''}`} lang={isHindi ? 'hi' : 'en'}>
      <div className="question-badges">
        {question.tracks.map((track) => (
          <span key={track} className="badge badge-neutral">
            {EXAM_TRACK_LABELS[track] ?? track}
          </span>
        ))}
        {question.circle && <span className="badge badge-neutral">Circle: {question.circle}</span>}
        <span className="badge badge-indigo" title="How hard the rule is to apply (1–3)">
          Difficulty L{question.difficultyLevel}
        </span>
        <span className="badge badge-neutral" title="Wording style of the explanations">
          Reading: {READING_LEVEL_LABELS[question.readingLevel]}
        </span>
      </div>

      <h2 className="question-stem">{question.stem}</h2>

      <div className="options-list" role="group" aria-label="Answer options">
        {question.options.map((option) => {
          const isSelected = selected === option.label;
          const isRight = option.label === question.correctOption;
          let cls = 'option-btn';
          if (answered) {
            cls += isRight ? ' option-correct' : isSelected ? ' option-incorrect' : ' option-muted';
          }
          return (
            <button
              key={option.label}
              type="button"
              className={cls}
              onClick={() => choose(option.label)}
              aria-pressed={isSelected}
              aria-disabled={answered}
            >
              <span className="option-label" aria-hidden="true">
                {option.label}
              </span>
              <span className="option-text">{option.text}</span>
              {answered && isRight && <span className="option-tag option-tag-correct">Correct</span>}
              {answered && isSelected && !isRight && (
                <span className="option-tag option-tag-incorrect">Incorrect</span>
              )}
            </button>
          );
        })}
      </div>

      {!answered && (
        <p className="select-hint">
          Choose an option to see the answer, why each option is right or wrong, and the official source.
        </p>
      )}

      {answered && (
        <div className="feedback-section" role="status" aria-live="polite">
          <div className={`alert ${isCorrect ? 'alert-success' : 'alert-danger'}`}>
            {isCorrect
              ? `Correct — Option ${question.correctOption} is the verified answer.`
              : `Not quite — you chose Option ${selected}. The verified answer is Option ${question.correctOption}.`}
          </div>

          <section className="explanations-box" aria-label="Option explanations">
            <h3>Why each option is right or wrong</h3>
            <ul className="explanations-list">
              {question.options.map((option) => {
                const isRight = option.label === question.correctOption;
                return (
                  <li key={option.label} className={`explanation-item${isRight ? ' is-correct' : ''}`}>
                    <div className="explanation-head">
                      <span className="option-pill">{option.label}</span>
                      <strong>{isRight ? 'Correct option' : 'Why incorrect'}</strong>
                    </div>
                    <p>{option.explanation}</p>
                  </li>
                );
              })}
            </ul>
          </section>

          <section className="citation-box" aria-label="Official citation">
            <span className="citation-heading">Official Citation</span>
            <p className="citation-details">
              <strong>{question.citation.documentTitle}</strong>
              {' · '}
              <span>{question.citation.clauseRef}</span>
              {' · '}
              <span>Page {question.citation.pageNumber}</span>
            </p>
            <a
              href={question.citation.officialUrl}
              target="_blank"
              rel="noopener noreferrer"
              className="citation-link"
            >
              Open official source
            </a>
          </section>
        </div>
      )}

      <div className="question-footer">
        <div className="question-footer-left">
          <button
            type="button"
            className="btn btn-ghost btn-sm"
            onClick={onToggleBookmark}
            aria-pressed={bookmarked}
          >
            {bookmarked ? 'Saved ✓' : 'Save for later'}
          </button>
          <button
            type="button"
            className="btn btn-ghost btn-sm"
            onClick={() => setShowReport((prev) => !prev)}
            aria-expanded={showReport}
          >
            Report this answer
          </button>
        </div>
        {answered && (
          <button type="button" className="btn btn-primary" onClick={onNext}>
            {isLast ? 'See results' : 'Next question'}
          </button>
        )}
      </div>

      {showReport && <ReportForm questionId={question.id} onClose={() => setShowReport(false)} />}
    </article>
  );
}
