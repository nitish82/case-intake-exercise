import { useState } from 'react';
import type { KeyboardEvent } from 'react';
import type { FieldDef } from '../types';

interface Props {
  def: FieldDef;
  /** The value to start from: what the reviewer already sees. */
  initial: unknown;
  /** Why the server refused the last attempt, if it did. */
  error: string | null;
  busy: boolean;
  onSave: (value: unknown) => void;
  onCancel: () => void;
}

function asText(value: unknown): string {
  if (Array.isArray(value)) return value.join(', ');
  return value === null || value === undefined ? '' : String(value);
}

function asCodes(value: unknown): string[] {
  return Array.isArray(value) ? value.map(String) : [];
}

/** Edits one value with the control its catalog type calls for. The server still checks the value against the catalog. */
export function FieldEditor({ def, initial, error, busy, onSave, onCancel }: Props) {
  const [text, setText] = useState(asText(initial));
  const [code, setCode] = useState(typeof initial === 'string' ? initial : (def.options?.[0]?.code ?? ''));
  const [codes, setCodes] = useState<string[]>(asCodes(initial));
  const [problem, setProblem] = useState<string | null>(null);

  const submit = () => {
    setProblem(null);
    switch (def.type) {
      case 'integer':
      case 'number': {
        const parsed = Number(text);
        if (text.trim() === '' || Number.isNaN(parsed)) {
          setProblem('Enter a number');
          return;
        }
        onSave(parsed);
        return;
      }
      case 'coded':
        onSave(code);
        return;
      case 'coded_multi':
        onSave(codes);
        return;
      case 'string_list':
        onSave(text.split(',').map((item) => item.trim()).filter((item) => item !== ''));
        return;
      default:
        onSave(text.trim());
    }
  };

  const onKeyDown = (event: KeyboardEvent<HTMLDivElement>) => {
    event.stopPropagation();
    if (event.key === 'Escape') {
      event.preventDefault();
      onCancel();
    } else if (event.key === 'Enter' && (event.target as HTMLElement).tagName === 'INPUT') {
      const type = (event.target as HTMLInputElement).type;
      if (type !== 'checkbox') {
        event.preventDefault();
        submit();
      }
    }
  };

  const label = `${def.label} (editing)`;
  return (
    <div className="editor" onKeyDown={onKeyDown} onClick={(e) => e.stopPropagation()}>
      {def.type === 'coded' ? (
        <select className="control" aria-label={label} value={code} onChange={(e) => setCode(e.target.value)} autoFocus>
          {(def.options ?? []).map((o) => (
            <option key={o.code} value={o.code}>
              {o.label}
            </option>
          ))}
        </select>
      ) : def.type === 'coded_multi' ? (
        <div className="chips" role="group" aria-label={label}>
          {(def.options ?? []).map((o) => (
            <label key={o.code} className="chip" data-on={codes.includes(o.code)}>
              <input
                type="checkbox"
                checked={codes.includes(o.code)}
                onChange={(e) =>
                  setCodes(e.target.checked ? [...codes, o.code] : codes.filter((c) => c !== o.code))
                }
              />
              {o.label}
            </label>
          ))}
        </div>
      ) : (
        <input
          className="control"
          aria-label={label}
          type={def.type === 'date' ? 'date' : def.type === 'integer' || def.type === 'number' ? 'number' : 'text'}
          value={text}
          onChange={(e) => setText(e.target.value)}
          placeholder={def.type === 'string_list' ? 'Separate items with commas' : undefined}
          autoFocus
        />
      )}
      {(problem ?? error) && (
        <p className="editor-error" role="alert">
          {problem ?? error}
        </p>
      )}
      <div className="editor-actions">
        <button type="button" className="button" disabled={busy} onClick={submit}>
          Save
        </button>
        <button type="button" className="button button-quiet" onClick={onCancel}>
          Cancel
        </button>
      </div>
    </div>
  );
}
