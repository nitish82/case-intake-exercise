import { render, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { App } from './App';
import type { Catalog, DocumentDetail, DocumentSummary } from './types';

/**
 * Field ids below are invented for these tests. They prove the UI renders whatever the catalog says,
 * without any id being known to the UI code.
 */
const catalog: Catalog = {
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

const text = 'The patient had a rash on 4 March 2026. Report written by Dr Who.';

const withCase: DocumentDetail = {
  id: 'X1',
  text,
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
          f_code: { status: 'extracted', value: 'b', confidence: 'high', provenance: [{ quote: 'patient', start: 4, end: 11 }] },
          f_blank: { status: 'unknown' },
          f_date: {
            status: 'extracted',
            value: '2026-03-04',
            confidence: 'medium',
            provenance: [{ quote: '4 March 2026', start: 26, end: 38 }],
          },
          f_multi: { status: 'extracted', value: ['x', 'y'], confidence: 'low', provenance: [{ quote: 'rash', start: 18, end: 22 }] },
          f_conflict: { status: 'conflict', note: 'x or y' },
        },
      },
      { case_index: 1, label: 'Second patient', fields: {} },
    ],
  },
};

const noCase: DocumentDetail = {
  id: 'X2',
  text: 'A complaint about a damaged box.',
  extraction: { document_id: 'X2', catalog_version: 'test', flags: ['no_adverse_event'], cases: [] },
};

const summaries: DocumentSummary[] = [
  { id: 'X1', title: 'Rash report', caseCount: 2, flags: [] },
  { id: 'X2', title: 'Damaged box', caseCount: 0, flags: ['no_adverse_event'] },
];

function mockApi(overrides: Record<string, () => Response | Promise<Response>> = {}) {
  const routes: Record<string, () => Response | Promise<Response>> = {
    '/api/catalog': () => Response.json(catalog),
    '/api/documents': () => Response.json(summaries),
    '/api/documents/X1': () => Response.json(withCase),
    '/api/documents/X2': () => Response.json(noCase),
    ...overrides,
  };
  vi.stubGlobal(
    'fetch',
    vi.fn((url: string) => {
      const route = routes[url];
      return Promise.resolve(route ? route() : new Response('nope', { status: 404 }));
    }),
  );
}

beforeEach(() => mockApi());
afterEach(() => vi.unstubAllGlobals());

describe('review screen', () => {
  it('shows a loading state, then the document and its fields', async () => {
    render(<App />);
    expect(screen.getByRole('status', { name: 'Loading' })).toBeInTheDocument();
    expect(await screen.findByText('A text field')).toBeInTheDocument();
    // Quote marks split the sentence into pieces, so check the pane's whole text.
    expect(document.querySelector('.doc-text')).toHaveTextContent('The patient had a rash on 4 March 2026.');
  });

  it('groups fields under catalog sections in catalog order', async () => {
    render(<App />);
    await screen.findByText('A text field');
    const headings = screen.getAllByRole('heading', { level: 3 }).map((h) => h.textContent);
    expect(headings).toEqual(['First section', 'Second section']);
  });

  it('renders each value with the control its catalog type calls for', async () => {
    render(<App />);
    await screen.findByText('A text field');
    expect(screen.getByLabelText('A text field')).toHaveValue('rash');
    expect(screen.getByRole('combobox', { name: 'A coded field' })).toHaveValue('b');
    expect(screen.getByRole('option', { name: 'Option A' })).toBeInTheDocument();
    expect(screen.getByLabelText('A date field')).toHaveAttribute('type', 'date');
    expect(screen.getByLabelText('A date field')).toHaveValue('2026-03-04');
    // The unambiguous ISO date is also shown as text, because browsers show dates in the viewer's locale.
    expect(screen.getByTitle('ISO 8601 date, year-month-day')).toHaveTextContent('2026-03-04');
    const multi = within(screen.getByRole('group', { name: 'A multi field' })).getAllByRole('checkbox');
    expect(multi).toHaveLength(2);
    expect(multi.every((box) => (box as HTMLInputElement).checked)).toBe(true);
  });

  it('keeps display-only value boxes out of the tab order so each field is one stop', async () => {
    render(<App />);
    await screen.findByText('A text field');
    expect(screen.getByLabelText('A text field')).toHaveAttribute('tabindex', '-1');
    expect(screen.getByLabelText('A date field')).toHaveAttribute('tabindex', '-1');
  });

  it('shows a field added to the catalog without any code change', async () => {
    render(<App />);
    expect(await screen.findByText('A field added later')).toBeInTheDocument();
  });

  it('gives unknown and conflict their own presentation', async () => {
    render(<App />);
    await screen.findByText('A text field');
    // One field is explicitly unknown; the field the output never mentions is shown as unknown too, not hidden.
    expect(screen.getAllByText('Not stated in the document')).toHaveLength(2);
    expect(screen.getByText('Document states conflicting values')).toBeInTheDocument();
    expect(screen.getAllByTitle('The document does not state this value')).toHaveLength(2);
    expect(screen.getByTitle('The document states incompatible values')).toBeInTheDocument();
  });

  it('highlights the quote when a field is selected, and selects the field when a quote is clicked', async () => {
    const user = userEvent.setup();
    const { container } = render(<App />);
    const row = (await screen.findByText('A text field')).closest('li') as HTMLElement;

    await user.click(row);
    // Overlapping quotes split the text at their edges, so join the marks that are active.
    const active = [...container.querySelectorAll('mark[data-active="true"]')].map((m) => m.textContent).join('');
    expect(active).toBe('a rash');
    expect(row).toHaveAttribute('aria-current', 'true');

    const dateMark = [...container.querySelectorAll('mark')].find((m) => m.textContent === '4 March 2026') as HTMLElement;
    await user.click(dateMark);
    expect(screen.getByText('A date field').closest('li')).toHaveAttribute('aria-current', 'true');
  });

  it('filters to the fields that need attention', async () => {
    const user = userEvent.setup();
    render(<App />);
    await screen.findByText('A text field');
    await user.click(screen.getByRole('button', { name: /Needs attention/ }));
    expect(screen.queryByText('A text field')).not.toBeInTheDocument();
    expect(screen.getByText('A date field')).toBeInTheDocument();
    expect(screen.getByText('A multi field')).toBeInTheDocument();
    expect(screen.getByText('A contradicted field')).toBeInTheDocument();
  });

  it('lets the reviewer switch between cases', async () => {
    const user = userEvent.setup();
    render(<App />);
    await screen.findByText('A text field');
    await user.click(screen.getByRole('tab', { name: 'Second patient' }));
    expect(screen.getAllByText('Not stated in the document').length).toBeGreaterThan(1);
  });

  it('shows an intentional empty state for a document with no case, with its reason and text', async () => {
    const user = userEvent.setup();
    render(<App />);
    await screen.findByText('A text field');
    await user.selectOptions(screen.getByRole('combobox', { name: 'Document' }), 'X2');
    expect(await screen.findByText('No case in this document')).toBeInTheDocument();
    expect(screen.getAllByText('no_adverse_event').length).toBeGreaterThan(0);
    expect(screen.getByText('A complaint about a damaged box.')).toBeInTheDocument();
  });

  it('shows an error with a retry when the backend fails', async () => {
    mockApi({ '/api/catalog': () => new Response('boom', { status: 500 }) });
    const user = userEvent.setup();
    render(<App />);
    expect(await screen.findByRole('alert')).toHaveTextContent('/api/catalog returned 500');

    mockApi();
    await user.click(screen.getByRole('button', { name: 'Try again' }));
    await waitFor(() => expect(screen.getByText('A text field')).toBeInTheDocument());
  });
});
