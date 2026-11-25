import { act, render, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { App } from './App';
import { mockApi, sent } from './test/fixtures';
import type { Reviews } from './types';

/** What another reviewer did, as the server would report it. */
const theirDecision: Reviews = {
  cases: { '0': { f_text: { action: 'reject', reviewed_at: '2026-02-02T10:00:00Z' } } },
};

const CONFLICT_MESSAGE =
  'This field was changed by someone else after you opened it. The screen has been refreshed with their decision; review it again.';

beforeEach(() => {
  sent.length = 0;
  mockApi();
});
afterEach(() => {
  vi.useRealTimers();
  vi.unstubAllGlobals();
});

describe('two reviewers at once', () => {
  it('tells the server which decision it was looking at, so nothing is overwritten unseen', async () => {
    const user = userEvent.setup();
    render(<App />);
    const row = (await screen.findByText('A text field')).closest('li') as HTMLElement;

    await user.click(row);
    await user.click(within(row).getByRole('button', { name: /Accept/ }));
    await waitFor(() => expect(within(row).getByText('Accepted')).toBeInTheDocument());
    expect(sent[0]?.body.basedOn).toBe('');

    await user.click(row);
    await user.click(within(row).getByRole('button', { name: 'Undo' }));
    await waitFor(() => expect(sent).toHaveLength(2));
    expect(sent[1]?.body.basedOn).toBe('2026-01-01T00:00:00Z');
  });

  it('on a conflict, shows the other reviewer’s decision and says what happened', async () => {
    mockApi(
      { '/api/documents/X1/reviews': () => Response.json(theirDecision) },
      () => Response.json({ message: CONFLICT_MESSAGE }, { status: 409 }),
    );
    const user = userEvent.setup();
    render(<App />);
    const row = (await screen.findByText('A text field')).closest('li') as HTMLElement;

    await user.click(row);
    await user.click(within(row).getByRole('button', { name: /Accept/ }));

    expect(await within(row).findByRole('alert')).toHaveTextContent('changed by someone else');
    await waitFor(() => expect(within(row).getByText('Rejected')).toBeInTheDocument());
    expect(within(row).queryByText('Accepted')).not.toBeInTheDocument();
    expect(screen.getByText('1 of 7 reviewed')).toBeInTheDocument();
  });

  it('shows a refusal that is not a conflict without refreshing anything', async () => {
    mockApi({}, () => Response.json({ message: 'The review could not be saved' }, { status: 500 }));
    const user = userEvent.setup();
    render(<App />);
    const row = (await screen.findByText('A text field')).closest('li') as HTMLElement;

    await user.click(row);
    await user.click(within(row).getByRole('button', { name: /Accept/ }));

    expect(await within(row).findByRole('alert')).toHaveTextContent('The review could not be saved');
    expect(within(row).queryByText('Accepted')).not.toBeInTheDocument();
  });

  it('picks up decisions other reviewers make while this one is idle', async () => {
    vi.useFakeTimers({ shouldAdvanceTime: true });
    render(<App />);
    const row = (await screen.findByText('A text field')).closest('li') as HTMLElement;
    expect(within(row).queryByText('Rejected')).not.toBeInTheDocument();

    // Another reviewer rejects the field; this screen has not been touched.
    mockApi({ '/api/documents/X1/reviews': () => Response.json(theirDecision) });
    await act(async () => {
      await vi.advanceTimersByTimeAsync(8500);
    });

    await waitFor(() => expect(within(row).getByText('Rejected')).toBeInTheDocument());
    expect(screen.getByText('1 of 7 reviewed')).toBeInTheDocument();
  });

  it('does not refresh underneath a reviewer who is editing', async () => {
    vi.useFakeTimers({ shouldAdvanceTime: true });
    const user = userEvent.setup({ advanceTimers: vi.advanceTimersByTime });
    render(<App />);
    const row = (await screen.findByText('A text field')).closest('li') as HTMLElement;
    await user.click(row);
    await user.click(within(row).getByRole('button', { name: /Edit/ }));
    const input = within(row).getByLabelText('A text field (editing)');
    await user.type(input, 'x');

    mockApi({ '/api/documents/X1/reviews': () => Response.json(theirDecision) });
    await act(async () => {
      await vi.advanceTimersByTimeAsync(8500);
    });

    expect(within(row).getByLabelText('A text field (editing)')).toHaveValue('rashx');
    expect(within(row).queryByText('Rejected')).not.toBeInTheDocument();
  });
});
