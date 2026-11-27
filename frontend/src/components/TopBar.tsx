import { flagText } from '../lib/flags';
import type { CaseResult, DocumentSummary } from '../types';

interface Progress {
  reviewed: number;
  total: number;
}

interface Props {
  documents: DocumentSummary[];
  selectedId: string | null;
  onSelectDocument: (id: string) => void;
  cases: CaseResult[];
  caseIndex: number;
  onSelectCase: (index: number) => void;
  progressOf: (document: DocumentSummary) => Progress;
  /** Other documents that describe the same case as the open one, with why. */
  duplicate: { ids: string[]; reason?: string } | null;
  onCompare: (otherId: string) => void;
  /** null hides the button (the read-only demo cannot add documents). */
  onAdd: (() => void) | null;
}

function caseWord(count: number): string {
  return count === 1 ? '1 case' : `${count} cases`;
}

export function TopBar(props: Props) {
  const { documents, selectedId, cases, caseIndex, duplicate } = props;
  const current = documents.find((d) => d.id === selectedId);
  const progress = current ? props.progressOf(current) : null;

  return (
    <header className="topbar">
      <div className="brand" aria-hidden="true">
        Case review
      </div>

      <label className="doc-picker">
        <span className="visually-hidden">Document</span>
        <select value={selectedId ?? ''} onChange={(e) => props.onSelectDocument(e.target.value)}>
          {documents.map((d) => {
            const p = props.progressOf(d);
            return (
              <option key={d.id} value={d.id}>
                {d.id} · {d.title || 'Untitled'} · {caseWord(d.caseCount)}
                {p.reviewed > 0 ? ` · ${p.reviewed}/${p.total} reviewed` : ''}
                {d.added ? ' · added by you' : ''}
              </option>
            );
          })}
        </select>
      </label>

      {progress && progress.total > 0 && (
        <div className="progress progress-doc" aria-label="Document review progress">
          <progress max={progress.total} value={progress.reviewed} />
          <span className="progress-text">
            {progress.reviewed}/{progress.total} reviewed
          </span>
        </div>
      )}

      {current && current.flags.length > 0 && (
        <ul className="flags" aria-label="Document flags">
          {current.flags.map((flag) => {
            const { label, detail } = flagText(flag);
            return (
              <li key={flag} className="flag" title={detail ?? label}>
                {label}
              </li>
            );
          })}
        </ul>
      )}

      {duplicate &&
        duplicate.ids.map((id) => (
          <button
            key={id}
            type="button"
            className="duplicate-chip"
            title={duplicate.reason}
            onClick={() => props.onCompare(id)}
          >
            <span aria-hidden="true">⧉</span> Possible duplicate of {id} · Compare
          </button>
        ))}

      {props.onAdd && (
        <button type="button" className="button button-quiet add-button" onClick={props.onAdd}>
          <span aria-hidden="true">＋</span> Add document
        </button>
      )}

      {cases.length > 1 && (
        <div className="case-tabs" role="tablist" aria-label="Cases in this document">
          {cases.map((c, i) => (
            <button
              key={c.case_index}
              type="button"
              role="tab"
              className="case-tab"
              aria-selected={i === caseIndex}
              onClick={() => props.onSelectCase(i)}
            >
              {c.label ?? `Case ${i + 1}`}
            </button>
          ))}
        </div>
      )}
    </header>
  );
}
