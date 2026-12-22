import { useState } from 'react';
import {
  EXAM_TRACK_LABELS,
  READING_LEVEL_LABELS,
  type OptionLabel,
  type StudentQuestionDto,
} from '../types/api';
import { ReportForm } from './ReportForm';

interface QuestionCardProps {
  question: StudentQuestionDto;
  index: number;
  total: number;
}

export function QuestionCard({ question, index, total }: QuestionCardProps) {
  const [selectedOption, setSelectedOption] = useState<OptionLabel | null>(null);
  const [showReportForm, setShowReportForm] = useState(false);

  const isAnswered = selectedOption !== null;
  const isHindi = question.language.toLowerCase() === 'hi';
  const isCorrectSelection = selectedOption === question.correctOption;

  return (
    <article
      className={`card question-card${isHindi ? ' lang-hi' : ''}`}
      lang={isHindi ? 'hi' : 'en'}
    >
      <div className="question-meta">
        <span className="question-counter">
          Question {index + 1} of {total}
        </span>

        <div className="question-badges">
          {question.tracks.map((track) => (
            <span key={track} className="badge badge-neutral">
              {EXAM_TRACK_LABELS[track] ?? track}
            </span>
          ))}
          {question.circle && (
            <span className="badge badge-neutral">Circle: {question.circle}</span>
          )}
          <span className="badge badge-neutral">
            {isHindi ? 'हिन्दी (HI)' : 'English (EN)'}
          </span>
          <span
            className="badge badge-indigo"
            title="Rule/question complexity (1–3)"
          >
            Difficulty L{question.difficultyLevel}
          </span>
          <span
            className="badge badge-neutral"
            title="Explanation wording style"
          >
            Reading: {READING_LEVEL_LABELS[question.readingLevel]}
          </span>
        </div>
      </div>

      <h2 className="question-stem">{question.stem}</h2>

      <div className="options-list" role="group" aria-label="Answer options">
        {question.options.map((option) => {
          const isSelected = selectedOption === option.label;
          const isCorrect = option.label === question.correctOption;

          let optionClass = 'option-btn';
          if (isAnswered) {
            if (isCorrect) {
              optionClass += ' option-correct';
            } else if (isSelected && !isCorrect) {
              optionClass += ' option-incorrect';
            } else {
              optionClass += ' option-muted';
            }
          }

          return (
            <button
              key={option.label}
              type="button"
              className={optionClass}
              onClick={() => setSelectedOption(option.label)}
              aria-pressed={isSelected}
            >
              <span className="option-label" aria-hidden="true">
                {option.label}
              </span>
              <span className="option-text">{option.text}</span>
              {isAnswered && isCorrect && (
                <span className="option-tag option-tag-correct">Correct</span>
              )}
              {isAnswered && isSelected && !isCorrect && (
                <span className="option-tag option-tag-incorrect">Incorrect</span>
              )}
            </button>
          );
        })}
      </div>

      {!isAnswered && (
        <p className="select-hint">
          Select an option (A–D) to reveal the correct answer, explanations for all four options, and the official citation.
        </p>
      )}

      {isAnswered && (
        <div className="feedback-section" role="status" aria-live="polite">
          <div className={`alert ${isCorrectSelection ? 'alert-success' : 'alert-danger'}`}>
            {isCorrectSelection
              ? `Correct — Option ${question.correctOption} is the verified answer.`
              : `Not quite — you selected Option ${selectedOption}. The verified answer is Option ${question.correctOption}.`}
          </div>

          <section className="explanations-box" aria-label="Option explanations">
            <h3>Explanations for all 4 options</h3>
            <ul className="explanations-list">
              {question.options.map((option) => {
                const isCorrect = option.label === question.correctOption;
                return (
                  <li
                    key={option.label}
                    className={`explanation-item${isCorrect ? ' is-correct' : ''}`}
                  >
                    <div className="explanation-head">
                      <span className="option-pill">{option.label}</span>
                      <strong>{isCorrect ? 'Correct option' : 'Why incorrect'}</strong>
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
        <button
          type="button"
          className="btn btn-ghost btn-sm"
          onClick={() => setShowReportForm((prev) => !prev)}
          aria-expanded={showReportForm}
        >
          Report this answer
        </button>

        {isAnswered && (
          <button
            type="button"
            className="btn btn-secondary btn-sm"
            onClick={() => setSelectedOption(null)}
          >
            Try again
          </button>
        )}
      </div>

      {showReportForm && (
        <ReportForm
          questionId={question.id}
          onClose={() => setShowReportForm(false)}
        />
      )}
    </article>
  );
}
