import { flagText } from '../lib/flags';

export function Skeleton() {
  return (
    <div className="skeleton" role="status" aria-label="Loading">
      <div className="skeleton-bar wide" />
      <div className="skeleton-bar" />
      <div className="skeleton-bar" />
      <div className="skeleton-bar wide" />
      <div className="skeleton-bar" />
    </div>
  );
}

export function ErrorState({ message, onRetry }: { message: string; onRetry: () => void }) {
  return (
    <div className="state" role="alert">
      <h2 className="state-title">The reports couldn't be loaded</h2>
      <p className="state-text">{message}</p>
      <button type="button" className="button" onClick={onRetry}>
        Try again
      </button>
    </div>
  );
}

/** The pipeline's flag for a document it could not read, for example an image-only PDF. */
const UNREADABLE_FLAG = 'unsupported_format';

export function NoCaseState({ flags }: { flags: string[] }) {
  const unreadable = flags.includes(UNREADABLE_FLAG);
  return (
    <div className="state state-calm">
      <h2 className="state-title">{unreadable ? "This report couldn't be read" : 'No reportable case found'}</h2>
      <p className="state-text">
        {unreadable
          ? 'No text could be taken from this file, so no fields were filled in.'
          : "A case needs an identifiable patient, a reporter, a suspect drug and an adverse event. This report doesn't include all four, so there is nothing to review."}
      </p>
      {flags.length > 0 && (
        <ul className="flags" aria-label="Reasons recorded">
          {flags.map((f) => {
            const { label, detail } = flagText(f);
            return (
              <li key={f} className="flag" title={detail ?? label}>
                {label}
              </li>
            );
          })}
        </ul>
      )}
    </div>
  );
}
