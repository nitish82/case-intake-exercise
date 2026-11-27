import { render, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { App } from './App';
import { added, mockApi, sent, summaries, withCase } from './test/fixtures';
import type { DocumentDetail } from './types';

const newDocument: DocumentDetail = {
  ...withCase,
  id: 'U01',
  text: 'A nurse reports a 67-year-old man with a bleed.',
  extraction: { ...withCase.extraction, document_id: 'U01' },
};

/** The server after one document has been added: it lists it and serves it. */
const afterAdding = {
  '/api/documents': () =>
    Response.json([...summaries, { id: 'U01', title: 'A nurse reports', caseCount: 1, flags: [], reviewedFields: 0, totalFields: 7, added: true }]),
  '/api/documents/U01': () => Response.json(newDocument),
};

beforeEach(() => {
  sent.length = 0;
  added.length = 0;
  mockApi();
});
afterEach(() => vi.unstubAllGlobals());

async function openDialog() {
  const user = userEvent.setup();
  render(<App />);
  await screen.findByText('A text field');
  await user.click(screen.getByRole('button', { name: /Add document/ }));
  const dialog = await screen.findByRole('dialog', { name: 'Add a document' });
  return { user, dialog };
}

describe('adding a document from the screen', () => {
  it('offers a file or pasted text, and cannot be sent empty', async () => {
    const { user, dialog } = await openDialog();
    expect(within(dialog).getByLabelText(/Report file/)).toHaveAttribute('accept', expect.stringContaining('.pdf'));
    expect(within(dialog).getByRole('button', { name: 'Add and open' })).toBeDisabled();

    await user.click(within(dialog).getByRole('button', { name: 'Paste text' }));
    expect(within(dialog).getByLabelText('Report text')).toBeInTheDocument();
    expect(within(dialog).getByRole('button', { name: 'Add and open' })).toBeDisabled();
  });

  it('sends pasted text and the chosen id, then opens the new document', async () => {
    const { user, dialog } = await openDialog();
    await user.click(within(dialog).getByRole('button', { name: 'Paste text' }));
    await user.type(within(dialog).getByLabelText('Report text'), 'A nurse reports a 67-year-old man with a bleed.');
    await user.type(within(dialog).getByLabelText(/Document id/), 'U01');
    mockApi(afterAdding);

    await user.click(within(dialog).getByRole('button', { name: 'Add and open' }));

    await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument());
    expect(added[0]?.get('text')).toBe('A nurse reports a 67-year-old man with a bleed.');
    expect(added[0]?.get('id')).toBe('U01');
    expect(await screen.findByRole('heading', { name: /U01/ })).toBeInTheDocument();
    expect(screen.getByRole('combobox', { name: 'Document' })).toHaveValue('U01');
    expect(screen.getByRole('option', { name: /U01 .* added/ })).toBeInTheDocument();
  });

  it('sends a chosen file', async () => {
    const { user, dialog } = await openDialog();
    const file = new File(['%PDF-1.4'], 'scan.pdf', { type: 'application/pdf' });
    await user.upload(within(dialog).getByLabelText(/Report file/), file);
    mockApi(afterAdding);

    await user.click(within(dialog).getByRole('button', { name: 'Add and open' }));

    await waitFor(() => expect(added).toHaveLength(1));
    expect((added[0]?.get('file') as File).name).toBe('scan.pdf');
    expect(added[0]?.has('id')).toBe(false);
  });

  it('keeps the dialog open and shows the server’s reason when it refuses', async () => {
    mockApi({}, undefined, () =>
      Response.json({ message: 'A document called D01 already exists. Choose another id.' }, { status: 409 }),
    );
    const { user, dialog } = await openDialog();
    await user.click(within(dialog).getByRole('button', { name: 'Paste text' }));
    await user.type(within(dialog).getByLabelText('Report text'), 'Some report');
    await user.type(within(dialog).getByLabelText(/Document id/), 'D01');
    await user.click(within(dialog).getByRole('button', { name: 'Add and open' }));

    expect(await within(dialog).findByRole('alert')).toHaveTextContent('already exists');
    expect(screen.getByRole('dialog')).toBeInTheDocument();
  });

  it('checks the id before sending', async () => {
    const { user, dialog } = await openDialog();
    await user.click(within(dialog).getByRole('button', { name: 'Paste text' }));
    await user.type(within(dialog).getByLabelText('Report text'), 'Some report');
    await user.type(within(dialog).getByLabelText(/Document id/), 'bad id!');
    expect(within(dialog).getByText(/letters, digits/)).toBeInTheDocument();
    expect(within(dialog).getByRole('button', { name: 'Add and open' })).toBeDisabled();
  });

  it('explains how to enable adding when the server has no model key', async () => {
    mockApi({ '/api/settings': () => Response.json({ addDocuments: false, model: 'claude/claude-haiku-5-5', passwordRequired: false }) });
    const { user, dialog } = await openDialog();
    expect(within(dialog).getByRole('note')).toHaveTextContent('ANTHROPIC_API_KEY');
    await user.click(within(dialog).getByRole('button', { name: 'Paste text' }));
    await user.type(within(dialog).getByLabelText('Report text'), 'Some report');
    expect(within(dialog).getByRole('button', { name: 'Add and open' })).toBeDisabled();
  });

  it('closes with Escape and leaves the review untouched', async () => {
    const { user } = await openDialog();
    await user.keyboard('{Escape}');
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
    await user.keyboard('a');
    expect(sent).toHaveLength(0);
  });

  it('asks for the password when the server requires one and sends it with the document', async () => {
    let header: string | null = null;
    mockApi({ '/api/settings': () => Response.json({ addDocuments: true, model: 'claude/claude-haiku-5-5', passwordRequired: true }) });
    const fetchMock = globalThis.fetch as unknown as { mock: { calls: [string, RequestInit?][] } };
    const { user, dialog } = await openDialog();
    await user.click(within(dialog).getByRole('button', { name: 'Paste text' }));
    await user.type(within(dialog).getByLabelText('Report text'), 'Some report');
    expect(within(dialog).getByRole('button', { name: 'Add and open' })).toBeDisabled();

    await user.type(within(dialog).getByLabelText('Password for adding documents'), 'correct horse');
    await user.click(within(dialog).getByRole('button', { name: 'Add and open' }));

    await waitFor(() => expect(added).toHaveLength(1));
    const call = fetchMock.mock.calls.find(([, init]) => init?.method === 'POST');
    header = (call?.[1]?.headers as Record<string, string>)['X-Upload-Password'] ?? null;
    expect(header).toBe('correct horse');
  });

  it('shows the refusal when the password is wrong', async () => {
    mockApi(
      { '/api/settings': () => Response.json({ addDocuments: true, model: 'claude/claude-haiku-5-5', passwordRequired: true }) },
      undefined,
      () => Response.json({ message: 'The password for adding documents is not right.' }, { status: 401 }),
    );
    const { user, dialog } = await openDialog();
    await user.click(within(dialog).getByRole('button', { name: 'Paste text' }));
    await user.type(within(dialog).getByLabelText('Report text'), 'Some report');
    await user.type(within(dialog).getByLabelText('Password for adding documents'), 'guess');
    await user.click(within(dialog).getByRole('button', { name: 'Add and open' }));
    expect(await within(dialog).findByRole('alert')).toHaveTextContent('password');
  });

  it('does not ask for a password when the server does not need one', async () => {
    const { dialog } = await openDialog();
    expect(within(dialog).queryByLabelText('Password for adding documents')).not.toBeInTheDocument();
  });
});
