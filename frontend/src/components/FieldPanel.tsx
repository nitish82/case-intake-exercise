import { useMemo } from 'react';
import { resultFor, reviewOf } from '../lib/fields';
import { countRisks, matchesFilter } from '../lib/risk';
import type { Filter } from '../lib/risk';
import type { Catalog, CaseResult, FieldDef, FieldResult, Reviews } from '../types';
import { FieldRow } from './FieldRow';

interface Props {
  catalog: Catalog;
  caseResult: CaseResult;
  caseIndex: number;
  reviews: Reviews;
  /** Hides the review buttons and their shortcuts (the read-only demo). */
  readOnly: boolean;
  selectedFieldId: string | null;
  editingFieldId: string | null;
  busy: boolean;
  /** The last refusal from the server, shown on the field it belongs to. */
  error: { fieldId: string; message: string } | null;
  onSelect: (fieldId: string) => void;
  onAccept: (fieldId: string) => void;
  onReject: (fieldId: string) => void;
  onClear: (fieldId: string) => void;
  onStartEdit: (fieldId: string) => void;
  onSaveEdit: (fieldId: string, value: unknown) => void;
  onCancelEdit: () => void;
  filter: Filter;
  onFilter: (filter: Filter) => void;
}

interface Row {
  def: FieldDef;
  result: FieldResult;
}

export function FieldPanel(props: Props) {
  const { catalog, caseResult, caseIndex, reviews, selectedFieldId, editingFieldId, filter } = props;
  const rows: Row[] = useMemo(
    () => catalog.fields.map((def) => ({ def, result: resultFor(caseResult, def) })),
    [catalog, caseResult],
  );
  const counts = useMemo(() => countRisks(rows.map((r) => r.result)), [rows]);
  const attention = counts.conflict + counts.low + counts.medium;
  const reviewed = rows.filter((r) => reviewOf(reviews, caseIndex, r.def.id)).length;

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
              onClick={() => props.onFilter(f.id)}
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
        <div className="progress" aria-label="Review progress">
          <progress max={rows.length} value={reviewed} />
          <span className="progress-text">
            {reviewed} of {rows.length} reviewed
          </span>
        </div>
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
                    review={reviewOf(reviews, caseIndex, def.id)}
                    selected={def.id === selectedFieldId}
                    readOnly={props.readOnly}
                    editing={def.id === editingFieldId}
                    busy={props.busy}
                    error={props.error?.fieldId === def.id ? props.error.message : null}
                    onSelect={() => props.onSelect(def.id)}
                    onAccept={() => props.onAccept(def.id)}
                    onReject={() => props.onReject(def.id)}
                    onClear={() => props.onClear(def.id)}
                    onStartEdit={() => props.onStartEdit(def.id)}
                    onSaveEdit={(value) => props.onSaveEdit(def.id, value)}
                    onCancelEdit={props.onCancelEdit}
                  />
                ))}
              </ul>
            </section>
          ))
        )}
      </div>

      <p className="shortcuts" aria-label="Keyboard shortcuts">
        <span>
          <kbd>J</kbd> <kbd>K</kbd> next, previous
        </span>
        {!props.readOnly && (
          <>
            <span>
              <kbd>A</kbd> accept
            </span>
            <span>
              <kbd>R</kbd> reject
            </span>
            <span>
              <kbd>E</kbd> edit
            </span>
          </>
        )}
      </p>
    </div>
  );
}
