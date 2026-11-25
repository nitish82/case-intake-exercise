import { useEffect, useMemo, useRef } from 'react';
import { splitByQuotes } from '../lib/highlight';
import type { QuoteSpan } from '../lib/highlight';

interface Props {
  title: string;
  /** Set when the text is a model's transcription of an image: the address of the original PDF to check it against. */
  originalUrl: string | null;
  text: string;
  /** Every quote of the case being reviewed, keyed by the field it supports. */
  spans: QuoteSpan[];
  activeKey: string | null;
  onSelectKey: (key: string) => void;
}

export function DocumentPane({ title, originalUrl, text, spans, activeKey, onSelectKey }: Props) {
  const segments = useMemo(() => splitByQuotes(text, spans), [text, spans]);
  const bodyRef = useRef<HTMLDivElement>(null);

  useEffect(() => {
    if (!activeKey) return;
    const first = bodyRef.current?.querySelector('mark[data-active="true"]');
    if (!first) return;
    const reduce = window.matchMedia?.('(prefers-reduced-motion: reduce)').matches ?? false;
    first.scrollIntoView({ block: 'center', behavior: reduce ? 'auto' : 'smooth' });
  }, [activeKey, text]);

  return (
    <section className="doc-pane" aria-label="Source document">
      <header className="pane-head">
        <h2 className="pane-title">{title}</h2>
        <span className="pane-meta">Source text</span>
      </header>
      {originalUrl && (
        <p className="transcribed-note" role="note">
          <strong>Transcribed from an image by a model.</strong> The quotes below point into this transcription, which can contain
          misreadings. Check it against the{' '}
          <a href={originalUrl} target="_blank" rel="noreferrer">
            original PDF
          </a>
          .
        </p>
      )}
      <div className="doc-scroll" ref={bodyRef}>
        <div className="doc-text" tabIndex={0}>
          {text.trim() === '' && <p className="placeholder">No text to show: this document has no text layer.</p>}
          {segments.map((segment, i) =>
            segment.keys.length === 0 ? (
              <span key={i}>{segment.text}</span>
            ) : (
              <mark
                key={i}
                className="quote-mark"
                data-active={activeKey !== null && segment.keys.includes(activeKey)}
                onClick={() => onSelectKey(segment.keys[0] as string)}
              >
                {segment.text}
              </mark>
            ),
          )}
        </div>
      </div>
    </section>
  );
}
