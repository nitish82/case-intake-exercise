import type { FieldDef } from '../types';

function asList(value: unknown): string[] {
  return Array.isArray(value) ? value.map((v) => String(v)) : [];
}

/** A value as a reviewer reads it: option labels for coded fields, joined lists, plain text otherwise. */
export function formatValue(def: FieldDef, value: unknown): string {
  const label = (code: string) => def.options?.find((o) => o.code === code)?.label ?? code;
  switch (def.type) {
    case 'coded':
      return label(String(value));
    case 'coded_multi':
      return asList(value).map(label).join(', ');
    case 'string_list': {
      const items = asList(value);
      return items.length === 0 ? '(none)' : items.join(', ');
    }
    default:
      return value === null || value === undefined ? '' : String(value);
  }
}

/** Whether two values say the same thing. Lists compare as sets, and text ignores case and surrounding space. */
export function valuesEqual(a: unknown, b: unknown): boolean {
  const norm = (v: unknown): string =>
    Array.isArray(v)
      ? JSON.stringify(v.map((x) => String(x).trim().toLowerCase()).sort())
      : String(v).trim().toLowerCase();
  return norm(a) === norm(b);
}
