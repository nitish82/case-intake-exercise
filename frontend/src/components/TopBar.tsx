import type { CaseResult, DocumentSummary } from '../types';

interface Props {
  documents: DocumentSummary[];
  selectedId: string | null;
  onSelectDocument: (id: string) => void;
  cases: CaseResult[];
  caseIndex: number;
  onSelectCase: (index: number) => void;
}

function caseWord(count: number): string {
  return count === 1 ? '1 case' : `${count} cases`;
}

export function TopBar({ documents, selectedId, onSelectDocument, cases, caseIndex, onSelectCase }: Props) {
  const current = documents.find((d) => d.id === selectedId);
  return (
    <header className="topbar">
      <div className="brand" aria-hidden="true">
        Case review
      </div>

      <label className="doc-picker">
        <span className="visually-hidden">Document</span>
        <select value={selectedId ?? ''} onChange={(e) => onSelectDocument(e.target.value)}>
          {documents.map((d) => (
            <option key={d.id} value={d.id}>
              {d.id} · {d.title || 'Untitled'} · {caseWord(d.caseCount)}
            </option>
          ))}
        </select>
      </label>

      {current && current.flags.length > 0 && (
        <ul className="flags" aria-label="Document flags">
          {current.flags.map((flag) => (
            <li key={flag} className="flag">
              {flag}
            </li>
          ))}
        </ul>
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
              onClick={() => onSelectCase(i)}
            >
              {c.label ?? `Case ${i + 1}`}
            </button>
          ))}
        </div>
      )}
    </header>
  );
}
