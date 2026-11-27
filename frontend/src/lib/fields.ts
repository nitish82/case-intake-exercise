import type { Catalog, CaseResult, FieldDef, FieldResult, ReviewEntry, Reviews } from '../types';
import { matchesFilter } from './risk';
import type { Filter } from './risk';

/** A field the catalog lists but the output lacks is shown as unknown, never hidden. */
export function resultFor(caseResult: CaseResult, def: FieldDef): FieldResult {
  return caseResult.fields[def.id] ?? { status: 'unknown', note: 'No value was extracted for this field' };
}

/** Field ids in the order a reviewer sees them: catalog section order, then field order, after the filter. */
export function visibleFieldIds(catalog: Catalog, caseResult: CaseResult, filter: Filter): string[] {
  return catalog.sections.flatMap((section) =>
    catalog.fields
      .filter((f) => f.section === section.id && matchesFilter(filter, resultFor(caseResult, f)))
      .map((f) => f.id),
  );
}

export function reviewOf(reviews: Reviews, caseIndex: number, fieldId: string): ReviewEntry | undefined {
  return reviews.cases[String(caseIndex)]?.[fieldId];
}

/** Returns new reviews with one decision set, or removed when entry is null. The input is not changed. */
export function withReview(reviews: Reviews, caseIndex: number, fieldId: string, entry: ReviewEntry | null): Reviews {
  const key = String(caseIndex);
  const forCase = { ...(reviews.cases[key] ?? {}) };
  if (entry) {
    forCase[fieldId] = entry;
  } else {
    delete forCase[fieldId];
  }
  return { cases: { ...reviews.cases, [key]: forCase } };
}

/** How many catalog fields have a decision, across all cases. */
export function countReviewed(reviews: Reviews, catalog: Catalog): number {
  const ids = new Set(catalog.fields.map((f) => f.id));
  return Object.values(reviews.cases).reduce(
    (total, forCase) => total + Object.keys(forCase).filter((id) => ids.has(id)).length,
    0,
  );
}

/** Whether two sets of decisions say the same thing: the same fields, decided the same way at the same moment. */
export function sameReviews(a: Reviews, b: Reviews): boolean {
  const flatten = (r: Reviews) =>
    Object.entries(r.cases)
      .flatMap(([caseKey, forCase]) =>
        Object.entries(forCase).map(([fieldId, e]) => `${caseKey}/${fieldId}/${e.action}/${e.reviewed_at}`),
      )
      .sort()
      .join('|');
  return flatten(a) === flatten(b);
}

/** What the reviewer sees as the value: the edit when there is one, otherwise what the model extracted. */
export function effectiveResult(result: FieldResult, review: ReviewEntry | undefined): FieldResult {
  if (review?.action === 'edit') {
    return { ...result, status: 'extracted', value: review.value };
  }
  return result;
}
