import type { Catalog, DocumentDetail, DocumentSummary } from './types';

async function getJson<T>(path: string): Promise<T> {
  const response = await fetch(path);
  if (!response.ok) {
    throw new Error(`${path} returned ${response.status}`);
  }
  return (await response.json()) as T;
}

export const api = {
  catalog: () => getJson<Catalog>('/api/catalog'),
  documents: () => getJson<DocumentSummary[]>('/api/documents'),
  document: (id: string) => getJson<DocumentDetail>(`/api/documents/${encodeURIComponent(id)}`),
};
