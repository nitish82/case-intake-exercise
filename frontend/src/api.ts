import type {
  Catalog,
  DocumentDetail,
  DocumentSummary,
  Duplicates,
  ReviewAction,
  ReviewResult,
} from './types';

async function failure(path: string, response: Response): Promise<Error> {
  // The server explains a refusal in the body (for example why an edited value is not valid).
  try {
    const body = (await response.json()) as { message?: string };
    if (body.message) return new Error(body.message);
  } catch {
    // No readable body: fall through to the status line.
  }
  return new Error(`${path} returned ${response.status}`);
}

async function getJson<T>(path: string): Promise<T> {
  const response = await fetch(path);
  if (!response.ok) throw await failure(path, response);
  return (await response.json()) as T;
}

export interface ReviewRequest {
  documentId: string;
  caseIndex: number;
  fieldId: string;
  action: ReviewAction | 'clear';
  value?: unknown;
}

export const api = {
  catalog: () => getJson<Catalog>('/api/catalog'),
  documents: () => getJson<DocumentSummary[]>('/api/documents'),
  document: (id: string) => getJson<DocumentDetail>(`/api/documents/${encodeURIComponent(id)}`),
  duplicates: () => getJson<Duplicates>('/api/duplicates'),
  review: async (request: ReviewRequest): Promise<ReviewResult> => {
    const path =
      `/api/documents/${encodeURIComponent(request.documentId)}/cases/${request.caseIndex}` +
      `/fields/${encodeURIComponent(request.fieldId)}`;
    const response = await fetch(path, {
      method: 'PATCH',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ action: request.action, value: request.value }),
    });
    if (!response.ok) throw await failure(path, response);
    return (await response.json()) as ReviewResult;
  },
};
