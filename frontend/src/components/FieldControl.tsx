import type { FieldDef, FieldResult } from '../types';

interface Props {
  def: FieldDef;
  result: FieldResult;
}

function asText(value: unknown): string {
  return value === null || value === undefined ? '' : String(value);
}

function asList(value: unknown): string[] {
  return Array.isArray(value) ? value.map(asText) : [];
}

/** Renders a value with the control its catalog type calls for. Values are shown, not edited, in this view. */
export function FieldControl({ def, result }: Props) {
  if (result.status === 'unknown') {
    return <p className="placeholder">Not stated in the document</p>;
  }
  if (result.status === 'conflict') {
    return <p className="placeholder">Document states conflicting values</p>;
  }

  const value = result.value;
  switch (def.type) {
    case 'string':
      return <input className="control" readOnly tabIndex={-1} aria-label={def.label} value={asText(value)} />;
    case 'integer':
    case 'number':
      return (
        <input
          className="control control-number"
          type="number"
          readOnly
          tabIndex={-1}
          aria-label={def.label}
          value={asText(value)}
        />
      );
    case 'date':
      // The browser shows a date in the viewer's locale (04/09/2026 can be 9 April or 4 September), so the
      // unambiguous ISO value is shown next to the control.
      return (
        <div className="date-wrap">
          <input
            className="control control-date"
            type="date"
            readOnly
            tabIndex={-1}
            aria-label={def.label}
            value={asText(value)}
          />
          <span className="iso" title="ISO 8601 date, year-month-day">
            {asText(value)}
          </span>
        </div>
      );
    case 'coded':
      return (
        <select className="control" disabled aria-label={def.label} value={asText(value)}>
          {(def.options ?? []).map((o) => (
            <option key={o.code} value={o.code}>
              {o.label}
            </option>
          ))}
        </select>
      );
    case 'coded_multi': {
      const chosen = new Set(asList(value));
      return (
        <div className="chips" role="group" aria-label={def.label}>
          {(def.options ?? []).map((o) => (
            <label key={o.code} className="chip" data-on={chosen.has(o.code)}>
              <input type="checkbox" disabled checked={chosen.has(o.code)} readOnly />
              {o.label}
            </label>
          ))}
        </div>
      );
    }
    case 'string_list': {
      const items = asList(value);
      return items.length === 0 ? (
        <p className="placeholder">None (the document says there are none)</p>
      ) : (
        <ul className="tags" aria-label={def.label}>
          {items.map((item) => (
            <li key={item} className="tag">
              {item}
            </li>
          ))}
        </ul>
      );
    }
  }
}
