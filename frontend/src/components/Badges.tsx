import type { Risk } from '../lib/risk';

interface BadgeSpec {
  icon: string;
  label: string;
}

/** Colour is never the only signal: every state has an icon and a word as well. */
const SPECS: Record<Risk, BadgeSpec> = {
  high: { icon: '✓', label: 'High' },
  medium: { icon: '◐', label: 'Medium' },
  low: { icon: '!', label: 'Low' },
  unknown: { icon: '?', label: 'Unknown' },
  conflict: { icon: '≠', label: 'Conflict' },
};

export function RiskBadge({ risk }: { risk: Risk }) {
  const spec = SPECS[risk];
  const title =
    risk === 'unknown'
      ? 'The document does not state this value'
      : risk === 'conflict'
        ? 'The document states incompatible values'
        : `${spec.label} confidence`;
  return (
    <span className="badge" data-risk={risk} title={title}>
      <span className="badge-icon" aria-hidden="true">
        {spec.icon}
      </span>
      {spec.label}
    </span>
  );
}

export function riskLabel(risk: Risk): string {
  return SPECS[risk].label;
}
