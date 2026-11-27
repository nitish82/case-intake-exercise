import { render, screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { App } from './App';
import { mockApi, sent } from './test/fixtures';

beforeEach(() => {
  sent.length = 0;
  mockApi();
});
afterEach(() => vi.unstubAllGlobals());

describe('the read-only online demo', () => {
  it('says it is read-only and offers no way to add a document', async () => {
    render(<App readOnly />);
    await screen.findByText('A text field');
    expect(screen.getByRole('note')).toHaveTextContent('Read-only demo');
    expect(screen.queryByRole('button', { name: /Add document/ })).not.toBeInTheDocument();
  });

  it('still highlights quotes and moves between fields, but shows no review buttons', async () => {
    const user = userEvent.setup();
    const { container } = render(<App readOnly />);
    await screen.findByText('A text field');

    await user.keyboard('j');
    const row = screen.getByText('A text field').closest('li') as HTMLElement;
    expect(row).toHaveAttribute('aria-current', 'true');
    expect(container.querySelector('mark[data-active="true"]')).toBeInTheDocument();
    expect(within(row).queryByRole('button', { name: /Accept/ })).not.toBeInTheDocument();
  });

  it('ignores the accept, reject and edit shortcuts and lists only the ones that work', async () => {
    const user = userEvent.setup();
    render(<App readOnly />);
    await screen.findByText('A text field');
    await user.keyboard('j');
    await user.keyboard('a');
    await user.keyboard('r');
    await user.keyboard('e');

    expect(sent).toHaveLength(0);
    expect(screen.queryByLabelText('A text field (editing)')).not.toBeInTheDocument();
    const hints = screen.getByLabelText('Keyboard shortcuts');
    expect(hints).toHaveTextContent('next, previous');
    expect(hints).not.toHaveTextContent('accept');
  });

  it('is off in the normal app', async () => {
    render(<App />);
    await screen.findByText('A text field');
    expect(screen.queryByText(/Read-only demo/)).not.toBeInTheDocument();
    expect(screen.getByRole('button', { name: /Add document/ })).toBeInTheDocument();
  });
});
