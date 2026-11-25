import { useMemo } from 'react';
import { countRisks, matchesFilter } from '../lib/risk';
import type { Filter } from '../lib/risk';
import type { Catalog, CaseResult, FieldDef, FieldResult } from '../types';
import { FieldRow } from './FieldRow';

interface Props {
  catalog: Catalog;
  caseResult: CaseResult;
  selectedFieldId: string | null;
  onSelect: (fieldId: string) => void;
  filter: Filter;
  onFilter: (filter: Filter) => void;
}

interface Row {
  def: FieldDef;
  result: FieldResult;
}

/** A field the catalog lists but the output lacks is shown as unknown, never hidden. */
function resultFor(caseResult: CaseResult, def: FieldDef): FieldResult {
  return caseResult.fields[def.id] ?? { status: 'unknown', note: 'No result was recorded for this field' };
}

export function FieldPanel({ catalog, caseResult, selectedFieldId, onSelect, filter, onFilter }: Props) {
  const rows: Row[] = useMemo(
    () => catalog.fields.map((def) => ({ def, result: resultFor(caseResult, def) })),
    [catalog, caseResult],
  );
  const counts = useMemo(() => countRisks(rows.map((r) => r.result)), [rows]);
  const attention = counts.conflict + counts.low + counts.medium;

  const filters: { id: Filter; label: string; count: number }[] = [
    { id: 'all', label: 'All', count: rows.length },
    { id: 'attention', label: 'Needs attention', count: attention },
    { id: 'unknown', label: 'Unknown', count: counts.unknown },
  ];

  const sections = catalog.sections
    .map((section) => ({
      section,
      rows: rows.filter((r) => r.def.section === section.id && matchesFilter(filter, r.result)),
    }))
    .filter((s) => s.rows.length > 0);

  return (
    <div className="field-panel">
      <div className="panel-toolbar">
        <div className="segmented" role="group" aria-label="Filter fields">
          {filters.map((f) => (
            <button
              key={f.id}
              type="button"
              className="segment"
              aria-pressed={filter === f.id}
              onClick={() => onFilter(f.id)}
            >
              {f.label}
              <span className="segment-count">{f.count}</span>
            </button>
          ))}
        </div>
        <p className="breakdown" aria-label="Breakdown">
          <span data-risk="conflict">{counts.conflict} conflict</span>
          <span data-risk="low">{counts.low} low</span>
          <span data-risk="medium">{counts.medium} medium</span>
          <span data-risk="unknown">{counts.unknown} unknown</span>
          <span data-risk="high">{counts.high} high</span>
        </p>
      </div>

      <div className="panel-scroll">
        {sections.length === 0 ? (
          <p className="empty-filter">No fields match this filter.</p>
        ) : (
          sections.map(({ section, rows: sectionRows }) => (
            <section key={section.id} className="section" aria-labelledby={`section-${section.id}`}>
              <h3 id={`section-${section.id}`} className="section-title">
                {section.label}
              </h3>
              <ul className="field-list">
                {sectionRows.map(({ def, result }) => (
                  <FieldRow
                    key={def.id}
                    def={def}
                    result={result}
                    selected={def.id === selectedFieldId}
                    onSelect={() => onSelect(def.id)}
                  />
                ))}
              </ul>
            </section>
          ))
        )}
      </div>
    </div>
  );
}
