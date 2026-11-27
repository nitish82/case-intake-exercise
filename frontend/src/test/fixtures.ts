import { vi } from 'vitest';
import type { Catalog, DocumentDetail, DocumentSummary, Duplicates } from '../types';

/**
 * Field ids below are invented for these tests. They prove the UI renders whatever the catalog says,
 * without any id being known to the UI code.
 */
export const catalog: Catalog = {
  catalog_version: 'test',
  sections: [
    { id: 's1', label: 'First section' },
    { id: 's2', label: 'Second section' },
  ],
  fields: [
    { id: 'f_text', label: 'A text field', section: 's1', type: 'string' },
    {
      id: 'f_code',
      label: 'A coded field',
      section: 's1',
      type: 'coded',
      options: [
        { code: 'a', label: 'Option A' },
        { code: 'b', label: 'Option B' },
      ],
    },
    { id: 'f_blank', label: 'A field the document is silent on', section: 's1', type: 'string' },
    { id: 'f_date', label: 'A date field', section: 's2', type: 'date' },
    { id: 'f_conflict', label: 'A contradicted field', section: 's2', type: 'string' },
    {
      id: 'f_multi',
      label: 'A multi field',
      section: 's2',
      type: 'coded_multi',
      options: [
        { code: 'x', label: 'Choice X' },
        { code: 'y', label: 'Choice Y' },
      ],
    },
    { id: 'f_new', label: 'A field added later', section: 's2', type: 'string_list' },
  ],
};

export const text = 'The patient had a rash on 4 March 2026. Report written by Dr Who.';

export const withCase: DocumentDetail = {
  id: 'X1',
  text,
  reviews: { cases: {} },
  extraction: {
    document_id: 'X1',
    catalog_version: 'test',
    flags: [],
    cases: [
      {
        case_index: 0,
        label: 'First patient',
        fields: {
          f_text: {
            status: 'extracted',
            value: 'rash',
            confidence: 'high',
            provenance: [{ quote: 'a rash', start: 16, end: 22 }],
          },
          f_code: {
            status: 'extracted',
            value: 'b',
            confidence: 'high',
            provenance: [{ quote: 'patient', start: 4, end: 11 }],
          },
          f_blank: { status: 'unknown' },
          f_date: {
            status: 'extracted',
            value: '2026-03-04',
            confidence: 'medium',
            provenance: [{ quote: '4 March 2026', start: 26, end: 38 }],
          },
          f_multi: {
            status: 'extracted',
            value: ['x', 'y'],
            confidence: 'low',
            provenance: [{ quote: 'rash', start: 18, end: 22 }],
          },
          f_conflict: { status: 'conflict', note: 'x or y' },
        },
      },
      { case_index: 1, label: 'Second patient', fields: {} },
    ],
  },
};

export const noCase: DocumentDetail = {
  id: 'X2',
  text: 'A complaint about a damaged box.',
  reviews: { cases: {} },
  extraction: { document_id: 'X2', catalog_version: 'test', flags: ['no_adverse_event'], cases: [] },
};

/** An image-only document: the pipeline had no text to read. */
export const unreadable: DocumentDetail = {
  id: 'X3',
  text: '',
  reviews: { cases: {} },
  extraction: { document_id: 'X3', catalog_version: 'test', flags: ['unsupported_format', 'image-only PDF'], cases: [] },
};

/** The same patient as X1, reported by someone else. */
export const sameCase: DocumentDetail = {
  id: 'X4',
  text: 'Second report: the patient developed a rash on 4 March 2026, written by a nurse.',
  reviews: { cases: {} },
  extraction: {
    document_id: 'X4',
    catalog_version: 'test',
    flags: [],
    cases: [
      {
        case_index: 0,
        fields: {
          f_text: {
            status: 'extracted',
            value: 'Rash',
            confidence: 'high',
            provenance: [{ quote: 'a rash', start: 38, end: 44 }],
          },
          f_code: {
            status: 'extracted',
            value: 'a',
            confidence: 'high',
            provenance: [{ quote: 'patient', start: 12, end: 19 }],
          },
          f_date: {
            status: 'extracted',
            value: '2026-03-04',
            confidence: 'high',
            provenance: [{ quote: '4 March 2026', start: 48, end: 60 }],
          },
        },
      },
    ],
  },
};

/** A document read from an image by a model. */
export const transcribed: DocumentDetail = {
  id: 'X5',
  text: 'Patient: Jo, 40 years',
  reviews: { cases: {} },
  extraction: {
    document_id: 'X5',
    catalog_version: 'test',
    flags: ['transcribed_from_image'],
    cases: [{ case_index: 0, fields: {} }],
  },
};

export const summaries: DocumentSummary[] = [
  { id: 'X1', title: 'Rash report', caseCount: 2, flags: [], reviewedFields: 0, totalFields: 14, added: false },
  { id: 'X2', title: 'Damaged box', caseCount: 0, flags: ['no_adverse_event'], reviewedFields: 0, totalFields: 0, added: false },
  {
    id: 'X3',
    title: '(no text: image-only PDF)',
    caseCount: 0,
    flags: ['unsupported_format'],
    reviewedFields: 0,
    totalFields: 0,
    added: false,
  },
  { id: 'X4', title: 'Second report', caseCount: 1, flags: [], reviewedFields: 0, totalFields: 7, added: false },
  { id: 'X5', title: 'Scanned form', caseCount: 1, flags: ['transcribed_from_image'], reviewedFields: 0, totalFields: 7, added: false },
];

export const duplicates: Duplicates = {
  groups: [{ document_ids: ['X1', 'X4'], confidence: 'high', reason: 'Same patient and the same rash.' }],
};

/** Review requests the screen sent, so tests can see exactly what was asked of the server. */
export const sent: { url: string; body: { action: string; value?: unknown; basedOn?: string } }[] = [];

/** A stand-in for the server's review endpoint: it refuses the value 'BAD' the way the catalog check would. */
function reviewResponse(body: { action: string; value?: unknown; basedOn?: string }): Response {
  if (body.action === 'edit' && body.value === 'BAD') {
    return Response.json({ message: 'The value is not valid for A text field: too long' }, { status: 400 });
  }
  const review =
    body.action === 'clear' ? null : { action: body.action, value: body.value, reviewed_at: '2026-01-01T00:00:00Z' };
  return Response.json({ review, reviewedFields: review ? sent.length : 0, totalFields: 14 });
}

/** Decides the answer to a review request in a test; return undefined to use the default answer. */
export type PatchHandler = (url: string, body: { action: string; value?: unknown; basedOn?: string }) => Response | undefined;

/** Decides the answer to adding a document in a test; return undefined to use the default answer. */
export type PostHandler = (url: string, body: FormData) => Response | undefined;

/** Documents added from the screen, so tests can see what was sent. */
export const added: FormData[] = [];

export function mockApi(
  overrides: Record<string, () => Response | Promise<Response>> = {},
  onPatch?: PatchHandler,
  onPost?: PostHandler,
) {
  const routes: Record<string, () => Response | Promise<Response>> = {
    '/api/catalog': () => Response.json(catalog),
    '/api/documents': () => Response.json(summaries),
    '/api/documents/X1': () => Response.json(withCase),
    '/api/documents/X2': () => Response.json(noCase),
    '/api/documents/X3': () => Response.json(unreadable),
    '/api/documents/X4': () => Response.json(sameCase),
    '/api/documents/X5': () => Response.json(transcribed),
    '/api/documents/X1/reviews': () => Response.json({ cases: {} }),
    '/api/duplicates': () => Response.json(duplicates),
    '/api/settings': () => Response.json({ addDocuments: true, model: 'claude/claude-haiku-5-5', passwordRequired: false }),
    ...overrides,
  };
  vi.stubGlobal(
    'fetch',
    vi.fn((url: string, init?: RequestInit) => {
      if (init?.method === 'POST') {
        const body = init.body as FormData;
        added.push(body);
        return Promise.resolve(
          onPost?.(url, body) ?? Response.json({ id: 'U01', model: 'claude/claude-haiku-5-5', caseCount: 1, flags: [] }),
        );
      }
      if (init?.method === 'PATCH') {
        const body = JSON.parse(String(init.body)) as { action: string; value?: unknown; basedOn?: string };
        sent.push({ url, body });
        return Promise.resolve(onPatch?.(url, body) ?? reviewResponse(body));
      }
      const route = routes[url];
      return Promise.resolve(route ? route() : new Response('nope', { status: 404 }));
    }),
  );
}
