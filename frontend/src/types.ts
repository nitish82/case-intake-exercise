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

/** What a reviewer did to one field. */
export type ReviewAction = 'accept' | 'reject' | 'edit';

export interface ReviewEntry {
  action: ReviewAction;
  /** Only for edit. */
  value?: unknown;
  reviewed_at: string;
}

/** Decisions by case index (as a string key), then field id. */
export interface Reviews {
  cases: Record<string, Record<string, ReviewEntry>>;
}

export interface DocumentSummary {
  id: string;
  title: string;
  caseCount: number;
  flags: string[];
  reviewedFields: number;
  totalFields: number;
  /** Added from the screen rather than part of the submitted set. */
  added: boolean;
}

/** Whether the server can process a document added from the screen (it needs a model key), and with which model. */
export interface AddSettings {
  addDocuments: boolean;
  model: string;
  /** A hosted copy asks for a password before it spends model credits on an added document. */
  passwordRequired: boolean;
}

/** What the server returns once an added document has been processed. */
export interface AddResult {
  id: string;
  model: string;
  caseCount: number;
  flags: string[];
}

export interface DocumentDetail {
  id: string;
  text: string;
  extraction: Extraction;
  reviews: Reviews;
}

export interface DuplicateGroup {
  document_ids: string[];
  confidence?: Confidence;
  reason?: string;
}

export interface Duplicates {
  groups: DuplicateGroup[];
}

/** The answer to a review request: the decision now in force (null once cleared) and the document's progress. */
export interface ReviewResult {
  review: ReviewEntry | null;
  reviewedFields: number;
  totalFields: number;
}
