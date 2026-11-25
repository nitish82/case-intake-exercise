import type { FieldResult } from '../types';

/** How a reviewer should treat a value. Ordered from most to least in need of attention. */
export type Risk = 'conflict' | 'low' | 'medium' | 'unknown' | 'high';

export type Filter = 'all' | 'attention' | 'unknown';

export function riskOf(result: FieldResult): Risk {
  if (result.status === 'conflict') return 'conflict';
  if (result.status === 'unknown') return 'unknown';
  return result.confidence ?? 'low';
}

/** Conflicts and values the model was not sure about. Unknown is a separate list, not a risk of being wrong. */
export function needsAttention(risk: Risk): boolean {
  return risk === 'conflict' || risk === 'low' || risk === 'medium';
}

export interface RiskCounts {
  conflict: number;
  unknown: number;
  low: number;
  medium: number;
  high: number;
}

export function countRisks(results: FieldResult[]): RiskCounts {
  const counts: RiskCounts = { conflict: 0, unknown: 0, low: 0, medium: 0, high: 0 };
  results.forEach((r) => {
    counts[riskOf(r)] += 1;
  });
  return counts;
}

export function matchesFilter(filter: Filter, result: FieldResult): boolean {
  const risk = riskOf(result);
  if (filter === 'attention') return needsAttention(risk);
  if (filter === 'unknown') return risk === 'unknown';
  return true;
}
