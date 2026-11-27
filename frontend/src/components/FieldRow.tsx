import { useEffect, useRef } from 'react';
import type { KeyboardEvent, MouseEvent } from 'react';
import { effectiveResult } from '../lib/fields';
import { formatValue } from '../lib/format';
import { riskOf } from '../lib/risk';
import type { FieldDef, FieldResult, ReviewEntry } from '../types';
import { RiskBadge } from './Badges';
import { FieldControl } from './FieldControl';
import { FieldEditor } from './FieldEditor';

interface Props {
  def: FieldDef;
  result: FieldResult;
  review: ReviewEntry | undefined;
  selected: boolean;
  readOnly: boolean;
  editing: boolean;
  busy: boolean;
  /** Why the server refused the last edit of this field. */
  error: string | null;
  onSelect: () => void;
  onAccept: () => void;
  onReject: () => void;
  onClear: () => void;
  onStartEdit: () => void;
  onSaveEdit: (value: unknown) => void;
  onCancelEdit: () => void;
}

const REVIEW_PILLS = {
  accept: { icon: '✓', label: 'Accepted' },
  reject: { icon: '✕', label: 'Rejected' },
  edit: { icon: '✎', label: 'Edited' },
} as const;

export function FieldRow(props: Props) {
  const { def, result, review, selected, editing, busy, error } = props;
  const risk = riskOf(result);
  const quotes = result.provenance ?? [];
  const shown = effectiveResult(result, review);
  const ref = useRef<HTMLLIElement>(null);

  // Keep the selected row visible when the selection moves by keyboard.
  useEffect(() => {
    if (selected) ref.current?.scrollIntoView({ block: 'nearest' });
  }, [selected]);

  const onKeyDown = (event: KeyboardEvent<HTMLLIElement>) => {
    if (event.target === event.currentTarget && (event.key === 'Enter' || event.key === ' ')) {
      event.preventDefault();
      props.onSelect();
    }
  };

  // Buttons inside the row act on the field without being treated as a click on the row.
  const act = (fn: () => void) => (event: MouseEvent) => {
    event.stopPropagation();
    fn();
  };

  const pill = review ? REVIEW_PILLS[review.action] : null;

  return (
    <li
      ref={ref}
      className="field"
      data-risk={risk}
      data-selected={selected}
      data-review={review?.action}
      aria-current={selected ? 'true' : undefined}
      tabIndex={0}
      onClick={props.onSelect}
      onKeyDown={onKeyDown}
    >
      <div className="field-head">
        <span className="field-label">{def.label}</span>
        <span className="field-badges">
          {pill && review && (
            <span className="review-pill" data-action={review.action}>
              <span aria-hidden="true">{pill.icon}</span> {pill.label}
            </span>
          )}
          <RiskBadge risk={risk} />
        </span>
      </div>

      {editing ? (
        <FieldEditor
          def={def}
          initial={shown.status === 'extracted' ? shown.value : undefined}
          error={error}
          busy={busy}
          onSave={props.onSaveEdit}
          onCancel={props.onCancelEdit}
        />
      ) : (
        <div className="value" data-rejected={review?.action === 'reject'}>
          <FieldControl def={def} result={shown} />
        </div>
      )}

      {review?.action === 'edit' && !editing && (
        <p className="was">
          Model said:{' '}
          {result.status === 'extracted' ? formatValue(def, result.value) : <em>no value ({result.status})</em>}
        </p>
      )}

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
      {/* A refused accept, reject or undo (for example a conflict with another reviewer) is shown here; the editor shows its own. */}
      {error && !editing && (
        <p className="editor-error" role="alert">
          {error}
        </p>
      )}

      {selected && !editing && !props.readOnly && (
        <div className="review-actions" role="group" aria-label={`Review ${def.label}`}>
          <button type="button" className="action" data-kind="accept" disabled={busy} onClick={act(props.onAccept)}>
            Accept <kbd>A</kbd>
          </button>
          <button type="button" className="action" data-kind="reject" disabled={busy} onClick={act(props.onReject)}>
            Reject <kbd>R</kbd>
          </button>
          <button type="button" className="action" data-kind="edit" disabled={busy} onClick={act(props.onStartEdit)}>
            Edit <kbd>E</kbd>
          </button>
          {review && (
            <button type="button" className="action action-quiet" disabled={busy} onClick={act(props.onClear)}>
              Undo
            </button>
          )}
        </div>
      )}
    </li>
  );
}
