import type { KeyboardEvent } from 'react';
import { riskOf } from '../lib/risk';
import type { FieldDef, FieldResult } from '../types';
import { RiskBadge } from './Badges';
import { FieldControl } from './FieldControl';

interface Props {
  def: FieldDef;
  result: FieldResult;
  selected: boolean;
  onSelect: () => void;
}

export function FieldRow({ def, result, selected, onSelect }: Props) {
  const risk = riskOf(result);
  const quotes = result.provenance ?? [];

  const onKeyDown = (event: KeyboardEvent<HTMLLIElement>) => {
    if (event.target === event.currentTarget && (event.key === 'Enter' || event.key === ' ')) {
      event.preventDefault();
      onSelect();
    }
  };

  return (
    <li
      className="field"
      data-risk={risk}
      data-selected={selected}
      aria-current={selected ? 'true' : undefined}
      tabIndex={0}
      onClick={onSelect}
      onKeyDown={onKeyDown}
    >
      <div className="field-head">
        <span className="field-label">{def.label}</span>
        <RiskBadge risk={risk} />
      </div>
      <FieldControl def={def} result={result} />
      {quotes.length > 0 && (
        <ul className="quotes" aria-label="Source quotes">
          {quotes.map((q) => (
            <li key={`${q.start}-${q.end}`} className="quote">
              “{q.quote}”
            </li>
          ))}
        </ul>
      )}
      {result.note && <p className="note">{result.note}</p>}
    </li>
  );
}
