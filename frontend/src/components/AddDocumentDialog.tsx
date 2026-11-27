import { useEffect, useState } from 'react';
import type { FormEvent } from 'react';
import { api } from '../api';
import type { AddResult, AddSettings } from '../types';

interface Props {
  /** null while the server's answer is not in yet. */
  settings: AddSettings | null;
  onAdded: (result: AddResult) => void;
  onClose: () => void;
}

type Source = 'file' | 'text';

const ID_PATTERN = /^[A-Za-z0-9_-]{1,40}$/;

/**
 * Adds a report from the screen. The server reads a PDF into text if needed, extracts the fields with the model and
 * records the exchange, exactly as the command line does, then the new document opens for review.
 */
export function AddDocumentDialog({ settings, onAdded, onClose }: Props) {
  const [source, setSource] = useState<Source>('file');
  const [file, setFile] = useState<File | null>(null);
  const [text, setText] = useState('');
  const [id, setId] = useState('');
  const [password, setPassword] = useState('');
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);

  const enabled = settings?.addDocuments ?? false;
  const needsPassword = settings?.passwordRequired ?? false;
  const idProblem = id.trim() !== '' && !ID_PATTERN.test(id.trim()) ? 'Use only letters, numbers, hyphens or underscores.' : null;
  const ready =
    enabled &&
    !busy &&
    !idProblem &&
    (!needsPassword || password !== '') &&
    (source === 'file' ? file !== null : text.trim() !== '');

  useEffect(() => {
    const onKey = (event: KeyboardEvent) => {
      if (event.key === 'Escape' && !busy) onClose();
    };
    window.addEventListener('keydown', onKey);
    return () => window.removeEventListener('keydown', onKey);
  }, [busy, onClose]);

  const submit = async (event: FormEvent) => {
    event.preventDefault();
    if (!ready) return;
    const form = new FormData();
    if (source === 'file' && file) form.append('file', file);
    if (source === 'text') form.append('text', text);
    if (id.trim()) form.append('id', id.trim());
    setBusy(true);
    setError(null);
    try {
      onAdded(await api.addDocument(form, needsPassword ? password : undefined));
    } catch (e: unknown) {
      setError(e instanceof Error ? e.message : "The report couldn't be added. Please try again.");
    } finally {
      setBusy(false);
    }
  };

  return (
    <div className="overlay" role="dialog" aria-modal="true" aria-labelledby="add-title">
      <form className="dialog" onSubmit={submit}>
        <header className="dialog-head">
          <h2 id="add-title" className="dialog-title">
            Add a report
          </h2>
          <p className="dialog-sub">
            Upload a report as a text file or PDF, or paste its text. The case fields are filled in automatically and the
            report opens for review. Scanned PDFs are supported.
          </p>
        </header>

        {!enabled && settings && (
          <p className="dialog-warning" role="note">
            Adding reports isn't available on this server yet. An administrator needs to connect the AI service. You can still
            review the existing reports.
          </p>
        )}

        <div className="segmented" role="group" aria-label="How to add the report">
          <button type="button" className="segment" aria-pressed={source === 'file'} onClick={() => setSource('file')}>
            Choose a file
          </button>
          <button type="button" className="segment" aria-pressed={source === 'text'} onClick={() => setSource('text')}>
            Paste text
          </button>
        </div>

        {source === 'file' ? (
          <label className="dialog-field" htmlFor="add-file">
            <span className="dialog-label">Report file (.txt or .pdf, up to 10 MB)</span>
            <input
              id="add-file"
              type="file"
              accept=".txt,.pdf,text/plain,application/pdf"
              disabled={busy}
              onChange={(e) => setFile(e.target.files?.[0] ?? null)}
            />
          </label>
        ) : (
          <label className="dialog-field" htmlFor="add-text">
            <span className="dialog-label">Report text</span>
            <textarea
              id="add-text"
              className="control dialog-text"
              rows={9}
              disabled={busy}
              value={text}
              onChange={(e) => setText(e.target.value)}
              placeholder="Paste the full report here"
            />
          </label>
        )}

        <label className="dialog-field" htmlFor="add-id">
          <span className="dialog-label">Report ID (optional)</span>
          <input
            id="add-id"
            className="control dialog-id"
            disabled={busy}
            value={id}
            onChange={(e) => setId(e.target.value)}
            placeholder="Assigned automatically if left blank"
          />
          {idProblem && <span className="editor-error">{idProblem}</span>}
        </label>

        {needsPassword && (
          <label className="dialog-field" htmlFor="add-password">
            <span className="dialog-label">Password</span>
            <input
              id="add-password"
              className="control dialog-id"
              type="password"
              autoComplete="current-password"
              disabled={busy}
              value={password}
              onChange={(e) => setPassword(e.target.value)}
            />
          </label>
        )}

        {busy && (
          <p className="dialog-progress" role="status">
            <span className="spinner" aria-hidden="true" /> Reading the report and filling in the fields. This usually takes 10
            to 30 seconds.
          </p>
        )}
        {error && (
          <p className="editor-error" role="alert">
            {error}
          </p>
        )}

        <div className="dialog-actions">
          <button type="submit" className="button" disabled={!ready}>
            {busy ? 'Adding…' : 'Add and open'}
          </button>
          <button type="button" className="button button-quiet" disabled={busy} onClick={onClose}>
            Cancel
          </button>
        </div>
      </form>
    </div>
  );
}
