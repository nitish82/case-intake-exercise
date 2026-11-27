import { render, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { App } from './App';
import { mockApi, sent, withCase } from './test/fixtures';
import type { DocumentDetail } from './types';

beforeEach(() => {
  sent.length = 0;
  mockApi();
});
afterEach(() => vi.unstubAllGlobals());

describe('review actions', () => {
  async function open() {
    const user = userEvent.setup();
    render(<App />);
    const row = (await screen.findByText('A text field')).closest('li') as HTMLElement;
    return { user, row };
  }

  it('accepts a field and shows it as accepted, with progress', async () => {
    const { user, row } = await open();
    await user.click(row);
    await user.click(within(row).getByRole('button', { name: /Accept/ }));

    await waitFor(() => expect(within(row).getByText('Accepted')).toBeInTheDocument());
    expect(sent).toHaveLength(1);
    expect(sent[0]?.url).toBe('/api/documents/X1/cases/0/fields/f_text');
    expect(sent[0]?.body.action).toBe('accept');
    expect(screen.getByText('1 of 7 reviewed')).toBeInTheDocument();
  });

  it('shows a rejected value struck through', async () => {
    const { user, row } = await open();
    await user.click(row);
    await user.click(within(row).getByRole('button', { name: /Reject/ }));
    await waitFor(() => expect(within(row).getByText('Rejected')).toBeInTheDocument());
    expect(row).toHaveAttribute('data-review', 'reject');
    expect(row.querySelector('.value')).toHaveAttribute('data-rejected', 'true');
  });

  it('edits a value, marks it as edited and shows what the model said', async () => {
    const { user, row } = await open();
    await user.click(row);
    await user.click(within(row).getByRole('button', { name: /Edit/ }));
    const input = within(row).getByLabelText('A text field (editing)');
    await user.clear(input);
    await user.type(input, 'erythema');
    await user.click(within(row).getByRole('button', { name: 'Save' }));

    await waitFor(() => expect(within(row).getByText('Edited')).toBeInTheDocument());
    expect(sent[0]?.body).toMatchObject({ action: 'edit', value: 'erythema' });
    expect(within(row).getByLabelText('A text field')).toHaveValue('erythema');
    expect(within(row).getByText(/Originally extracted:/)).toHaveTextContent('rash');
    expect(row).toHaveAttribute('data-review', 'edit');
  });

  it('keeps the editor open and shows the reason when the server refuses a value', async () => {
    const { user, row } = await open();
    await user.click(row);
    await user.click(within(row).getByRole('button', { name: /Edit/ }));
    const input = within(row).getByLabelText('A text field (editing)');
    await user.clear(input);
    await user.type(input, 'BAD');
    await user.click(within(row).getByRole('button', { name: 'Save' }));

    expect(await within(row).findByRole('alert')).toHaveTextContent(
      'The value is not valid for A text field: too long',
    );
    expect(within(row).getByLabelText('A text field (editing)')).toBeInTheDocument();
    expect(within(row).queryByText('Edited')).not.toBeInTheDocument();
  });

  it('edits a catalog-driven control: a coded field offers its options', async () => {
    const { user } = await open();
    const row = screen.getByText('A coded field').closest('li') as HTMLElement;
    await user.click(row);
    await user.click(within(row).getByRole('button', { name: /Edit/ }));
    const select = within(row).getByRole('combobox', { name: 'A coded field (editing)' });
    await user.selectOptions(select, 'a');
    await user.click(within(row).getByRole('button', { name: 'Save' }));
    await waitFor(() => expect(sent[0]?.body).toMatchObject({ action: 'edit', value: 'a' }));
  });

  it('can undo a decision', async () => {
    const { user, row } = await open();
    await user.click(row);
    await user.click(within(row).getByRole('button', { name: /Accept/ }));
    await waitFor(() => expect(within(row).getByText('Accepted')).toBeInTheDocument());
    await user.click(row);
    await user.click(within(row).getByRole('button', { name: 'Undo' }));
    await waitFor(() => expect(within(row).queryByText('Accepted')).not.toBeInTheDocument());
    expect(sent.at(-1)?.body.action).toBe('clear');
  });

  it('shows decisions the server already holds', async () => {
    const reviewed: DocumentDetail = {
      ...withCase,
      reviews: { cases: { '0': { f_text: { action: 'accept', reviewed_at: '2026-01-01T00:00:00Z' } } } },
    };
    mockApi({ '/api/documents/X1': () => Response.json(reviewed) });
    render(<App />);
    const row = (await screen.findByText('A text field')).closest('li') as HTMLElement;
    expect(within(row).getByText('Accepted')).toBeInTheDocument();
  });
});

describe('keyboard', () => {
  it('moves between fields with J and K, in the order shown on screen', async () => {
    const user = userEvent.setup();
    render(<App />);
    await screen.findByText('A text field');

    await user.keyboard('j');
    expect(screen.getByText('A text field').closest('li')).toHaveAttribute('aria-current', 'true');
    await user.keyboard('j');
    expect(screen.getByText('A coded field').closest('li')).toHaveAttribute('aria-current', 'true');
    await user.keyboard('k');
    expect(screen.getByText('A text field').closest('li')).toHaveAttribute('aria-current', 'true');
  });

  it('accepts with A and rejects with R, then moves on to the next field', async () => {
    const user = userEvent.setup();
    render(<App />);
    await screen.findByText('A text field');

    await user.keyboard('j');
    await user.keyboard('a');
    await waitFor(() => expect(sent).toHaveLength(1));
    expect(sent[0]).toMatchObject({ url: '/api/documents/X1/cases/0/fields/f_text', body: { action: 'accept' } });
    await waitFor(() =>
      expect(screen.getByText('A coded field').closest('li')).toHaveAttribute('aria-current', 'true'),
    );

    await user.keyboard('r');
    await waitFor(() => expect(sent).toHaveLength(2));
    expect(sent[1]).toMatchObject({ url: '/api/documents/X1/cases/0/fields/f_code', body: { action: 'reject' } });
  });

  it('opens the editor with E, and typing shortcut letters inside it does not trigger a shortcut', async () => {
    const user = userEvent.setup();
    render(<App />);
    await screen.findByText('A text field');
    await user.keyboard('j');
    await user.keyboard('e');

    const input = await screen.findByLabelText('A text field (editing)');
    await user.type(input, 'ar');
    expect(sent).toHaveLength(0);
    await user.keyboard('{Escape}');
    expect(screen.queryByLabelText('A text field (editing)')).not.toBeInTheDocument();
  });

  it('follows the filter: next goes to the next field that is shown', async () => {
    const user = userEvent.setup();
    render(<App />);
    await screen.findByText('A text field');
    await user.click(screen.getByRole('button', { name: /Needs attention/ }));
    await user.keyboard('j');
    expect(screen.getByText('A date field').closest('li')).toHaveAttribute('aria-current', 'true');
  });

  it('still accepts with A after clicking on the value box of a field', async () => {
    const user = userEvent.setup();
    render(<App />);
    await screen.findByText('A text field');
    // Clicking the shown value focuses its read-only box; that must not swallow the shortcut.
    await user.click(screen.getByLabelText('A text field'));
    await user.keyboard('a');
    await waitFor(() => expect(sent).toHaveLength(1));
    expect(sent[0]).toMatchObject({ url: '/api/documents/X1/cases/0/fields/f_text', body: { action: 'accept' } });
  });

  it('does nothing when no field is selected and A is pressed', async () => {
    const user = userEvent.setup();
    render(<App />);
    await screen.findByText('A text field');
    await user.keyboard('a');
    expect(sent).toHaveLength(0);
  });
});

describe('duplicates', () => {
  it('shows a banner on a document that has a duplicate, and none on one that has not', async () => {
    const user = userEvent.setup();
    render(<App />);
    expect(await screen.findByRole('button', { name: /Possible duplicate of X4/ })).toBeInTheDocument();

    await user.selectOptions(screen.getByRole('combobox', { name: 'Document' }), 'X2');
    await screen.findByText('No reportable case found');
    expect(screen.queryByRole('button', { name: /Possible duplicate of/ })).not.toBeInTheDocument();
  });

  it('compares the two documents: matching and differing fields, and both texts', async () => {
    const user = userEvent.setup();
    render(<App />);
    await user.click(await screen.findByRole('button', { name: /Possible duplicate of X4/ }));

    const dialog = await screen.findByRole('dialog', { name: 'Compare possible duplicates' });
    expect(within(dialog).getByText('X1 and X4 may describe the same case')).toBeInTheDocument();
    expect(within(dialog).getByText('Same patient and the same rash.')).toBeInTheDocument();

    // Same value (ignoring case) matches; a different option differs; a value only one side has is reported.
    const rowFor = (label: string) => within(dialog).getByText(label).closest('tr') as HTMLElement;
    expect(rowFor('A text field')).toHaveAttribute('data-verdict', 'match');
    expect(rowFor('A coded field')).toHaveAttribute('data-verdict', 'differ');
    expect(rowFor('A coded field')).toHaveTextContent('Option B');
    expect(rowFor('A coded field')).toHaveTextContent('Option A');
    expect(rowFor('A multi field')).toHaveAttribute('data-verdict', 'only-left');
    expect(rowFor('A field the document is silent on')).toHaveAttribute('data-verdict', 'none');

    expect(within(dialog).getByRole('region', { name: 'Text of X1' })).toHaveTextContent('The patient had a rash');
    expect(within(dialog).getByRole('region', { name: 'Text of X4' })).toHaveTextContent('Second report');
    expect(within(dialog).getByText(/Only the first case of each report is compared/)).toBeInTheDocument();
  });

  it('closes with Escape', async () => {
    const user = userEvent.setup();
    render(<App />);
    await user.click(await screen.findByRole('button', { name: /Possible duplicate of X4/ }));
    await screen.findByRole('dialog');
    await user.keyboard('{Escape}');
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
  });

  it('still works when the duplicates cannot be loaded', async () => {
    mockApi({ '/api/duplicates': () => new Response('boom', { status: 500 }) });
    render(<App />);
    expect(await screen.findByText('A text field')).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: /Possible duplicate of/ })).not.toBeInTheDocument();
  });
});

describe('documents that could not be read', () => {
  it('says the document could not be read instead of claiming there is no case', async () => {
    const user = userEvent.setup();
    render(<App />);
    await screen.findByText('A text field');
    await user.selectOptions(screen.getByRole('combobox', { name: 'Document' }), 'X3');
    expect(await screen.findByText("This report couldn't be read")).toBeInTheDocument();
    expect(screen.queryByText('No reportable case found')).not.toBeInTheDocument();
    expect(screen.getByText(/No text is available for this report/)).toBeInTheDocument();
  });
});

describe('documents read from an image', () => {
  it('warns that the text is a transcription and links to the original PDF', async () => {
    const user = userEvent.setup();
    render(<App />);
    await screen.findByText('A text field');
    expect(screen.queryByRole('note')).not.toBeInTheDocument();

    await user.selectOptions(screen.getByRole('combobox', { name: 'Document' }), 'X5');
    const note = await screen.findByRole('note');
    expect(note).toHaveTextContent('Read from a scanned image');
    expect(within(note).getByRole('link', { name: 'original PDF' })).toHaveAttribute(
      'href',
      '/api/documents/X5/original',
    );
  });
});
