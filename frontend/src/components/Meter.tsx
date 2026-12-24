interface MeterProps {
  value: number;
  max: number;
  label: string;
  tone?: 'accent' | 'warn';
}

export function Meter({ value, max, label, tone = 'accent' }: MeterProps) {
  const clamped = Math.min(value, max);
  const percent = max > 0 ? Math.round((clamped / max) * 100) : 0;
  return (
    <div
      className={`meter meter-${tone}`}
      role="progressbar"
      aria-label={label}
      aria-valuemin={0}
      aria-valuemax={max}
      aria-valuenow={clamped}
    >
      <span style={{ width: `${percent}%` }} />
    </div>
  );
}
