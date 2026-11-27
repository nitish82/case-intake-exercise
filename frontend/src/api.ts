import type {
  AddResult,
  AddSettings,
  Catalog,
  DocumentDetail,
  DocumentSummary,
  Duplicates,
  ReviewAction,
  ReviewResult,
  Reviews,
} from './types';

/** A request the server refused or could not answer. The status lets a caller tell a conflict from a failure. */
export class ApiError extends Error {
  readonly status: number;

  constructor(message: string, status: number) {
    super(message);
    this.name = 'ApiError';
    this.status = status;
  }
}

async function failure(response: Response): Promise<ApiError> {
  // The server explains a refusal in the body (for example why an edited value is not valid).
  try {
    const body = (await response.json()) as { message?: string };
    if (body.message) return new ApiError(body.message, response.status);
  } catch {
    // No readable body: fall through to the status line.
  }
  // Keep the technical detail off the screen; the status code is enough to tell support what happened.
  return new ApiError(`Something went wrong (error ${response.status}). Please try again.`, response.status);
}

async function getJson<T>(path: string): Promise<T> {
  const response = await fetch(path);
  if (!response.ok) throw await failure(response);
  return (await response.json()) as T;
}

export interface ReviewRequest {
  documentId: string;
  caseIndex: number;
  fieldId: string;
  action: ReviewAction | 'clear';
  value?: unknown;
  /**
   * The reviewed_at of the decision this screen is showing for the field ("" when it shows none). If someone else has
   * changed the field since, the server refuses the save with a conflict instead of overwriting their decision.
   */
  basedOn: string;
}

export const api = {
  catalog: () => getJson<Catalog>('/api/catalog'),
  documents: () => getJson<DocumentSummary[]>('/api/documents'),
  document: (id: string) => getJson<DocumentDetail>(`/api/documents/${encodeURIComponent(id)}`),
  reviews: (id: string) => getJson<Reviews>(`/api/documents/${encodeURIComponent(id)}/reviews`),
  duplicates: () => getJson<Duplicates>('/api/duplicates'),
  settings: () => getJson<AddSettings>('/api/settings'),
  /** Sends a .txt or .pdf file, or pasted text, with an optional id. The server runs the pipeline on it before answering. */
  addDocument: async (form: FormData, password?: string): Promise<AddResult> => {
    const path = '/api/documents';
    const headers: Record<string, string> = password ? { 'X-Upload-Password': password } : {};
    const response = await fetch(path, { method: 'POST', body: form, headers });
    if (!response.ok) throw await failure(response);
    return (await response.json()) as AddResult;
  },
  review: async (request: ReviewRequest): Promise<ReviewResult> => {
    const path =
      `/api/documents/${encodeURIComponent(request.documentId)}/cases/${request.caseIndex}` +
      `/fields/${encodeURIComponent(request.fieldId)}`;
    const response = await fetch(path, {
      method: 'PATCH',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ action: request.action, value: request.value, basedOn: request.basedOn }),
    });
    if (!response.ok) throw await failure(response);
    return (await response.json()) as ReviewResult;
  },
};
