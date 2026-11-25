/** Shapes served by the backend API. Field ids are data, never named in this source. */

export type FieldType =
  | 'string'
  | 'integer'
  | 'number'
  | 'date'
  | 'coded'
  | 'coded_multi'
  | 'string_list';

export type Status = 'extracted' | 'unknown' | 'conflict';
export type Confidence = 'high' | 'medium' | 'low';

export interface Option {
  code: string;
  label: string;
}

export interface FieldDef {
  id: string;
  label: string;
  section: string;
  type: FieldType;
  options?: Option[];
  validation?: { pattern?: string; min?: number; max?: number };
  guidance?: string;
}

export interface Section {
  id: string;
  label: string;
}

export interface Catalog {
  catalog_version: string;
  sections: Section[];
  fields: FieldDef[];
}

export interface Provenance {
  quote: string;
  start: number;
  end: number;
}

export interface FieldResult {
  status: Status;
  value?: unknown;
  confidence?: Confidence;
  provenance?: Provenance[];
  note?: string;
}

export interface CaseResult {
  case_index: number;
  label?: string;
  fields: Record<string, FieldResult>;
}

export interface Extraction {
  document_id: string;
  catalog_version: string;
  model?: string;
  flags?: string[];
  cases: CaseResult[];
}

export interface DocumentSummary {
  id: string;
  title: string;
  caseCount: number;
  flags: string[];
}

export interface DocumentDetail {
  id: string;
  text: string;
  extraction: Extraction;
}
