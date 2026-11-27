import { useEffect, useMemo } from 'react';
import { resultFor } from '../lib/fields';
import { formatValue, valuesEqual } from '../lib/format';
import type { Catalog, DocumentDetail, DuplicateGroup, FieldDef } from '../types';

interface Props {
  catalog: Catalog;
  current: DocumentDetail;
  other: DocumentDetail;
  group: DuplicateGroup;
  onClose: () => void;
}

type Verdict = 'match' | 'differ' | 'only-left' | 'only-right' | 'none';

const VERDICT_TEXT: Record<Verdict, { icon: string; label: string }> = {
  match: { icon: '=', label: 'Match' },
  differ: { icon: '≠', label: 'Differ' },
  'only-left': { icon: '←', label: 'Only here' },
  'only-right': { icon: '→', label: 'Only there' },
  none: { icon: '–', label: 'Unknown in both' },
};

interface Row {
  def: FieldDef;
  left: string | null;
  right: string | null;
  verdict: Verdict;
}

function compare(catalog: Catalog, current: DocumentDetail, other: DocumentDetail): Row[] {
  const a = current.extraction.cases[0];
  const b = other.extraction.cases[0];
  return catalog.fields.map((def) => {
    const left = a ? resultFor(a, def) : undefined;
    const right = b ? resultFor(b, def) : undefined;
    const hasLeft = left?.status === 'extracted';
    const hasRight = right?.status === 'extracted';
    const verdict: Verdict =
      hasLeft && hasRight
        ? valuesEqual(left?.value, right?.value)
          ? 'match'
          : 'differ'
        : hasLeft
          ? 'only-left'
          : hasRight
            ? 'only-right'
            : 'none';
    return {
      def,
      left: hasLeft ? formatValue(def, left?.value) : null,
      right: hasRight ? formatValue(def, right?.value) : null,
      verdict,
    };
  });
}

/** Two documents that describe the same case, side by side: which fields match, which differ, and both texts. */
export function CompareView({ catalog, current, other, group, onClose }: Props) {
  const rows = useMemo(() => compare(catalog, current, other), [catalog, current, other]);
  const matches = rows.filter((r) => r.verdict === 'match').length;
  const differs = rows.filter((r) => r.verdict === 'differ' || r.verdict === 'only-left' || r.verdict === 'only-right').length;
  const severalCases = current.extraction.cases.length > 1 || other.extraction.cases.length > 1;

  useEffect(() => {
    const onKey = (event: KeyboardEvent) => {
      if (event.key === 'Escape') onClose();
    };
    window.addEventListener('keydown', onKey);
    return () => window.removeEventListener('keydown', onKey);
  }, [onClose]);

  return (
    <div className="overlay" role="dialog" aria-modal="true" aria-label="Compare possible duplicates">
      <div className="compare">
        <header className="compare-head">
          <div>
            <h2 className="compare-title">
              {current.id} and {other.id} may describe the same case
            </h2>
            {group.reason && <p className="compare-reason">{group.reason}</p>}
          </div>
          <div className="compare-stats">
            <span className="stat" data-kind="match">
              {matches} match
            </span>
            <span className="stat" data-kind="differ">
              {differs} differ
            </span>
            {group.confidence && <span className="stat">{group.confidence} confidence</span>}
            <button type="button" className="button button-quiet" onClick={onClose} autoFocus>
              Close <kbd>Esc</kbd>
            </button>
          </div>
        </header>

        <div className="compare-body">
          <div className="compare-table-wrap">
            <table className="compare-table">
              <thead>
                <tr>
                  <th scope="col">Field</th>
                  <th scope="col">{current.id}</th>
                  <th scope="col">{other.id}</th>
                  <th scope="col">Result</th>
                </tr>
              </thead>
              <tbody>
                {rows.map((row) => (
                  <tr key={row.def.id} data-verdict={row.verdict}>
                    <th scope="row">{row.def.label}</th>
                    <td>{row.left ?? <em>not stated</em>}</td>
                    <td>{row.right ?? <em>not stated</em>}</td>
                    <td>
                      <span className="verdict" data-verdict={row.verdict}>
                        <span aria-hidden="true">{VERDICT_TEXT[row.verdict].icon}</span> {VERDICT_TEXT[row.verdict].label}
                      </span>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
            {severalCases && <p className="note">Only the first case of each report is compared.</p>}
          </div>

          <div className="compare-texts">
            {[current, other].map((doc) => (
              <section key={doc.id} className="doc-pane" aria-label={`Text of ${doc.id}`}>
                <header className="pane-head">
                  <h3 className="pane-title">{doc.id}</h3>
                  <span className="pane-meta">Report</span>
                </header>
                <div className="doc-scroll">
                  <div className="doc-text" tabIndex={0}>
                    {doc.text || 'No text is available for this report.'}
                  </div>
                </div>
              </section>
            ))}
          </div>
        </div>
      </div>
    </div>
  );
}
