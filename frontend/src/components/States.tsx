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
      <h2 className="state-title">Something went wrong</h2>
      <p className="state-text">{message}</p>
      <button type="button" className="button" onClick={onRetry}>
        Try again
      </button>
    </div>
  );
}

export function NoCaseState({ flags }: { flags: string[] }) {
  return (
    <div className="state state-calm">
      <h2 className="state-title">No case in this document</h2>
      <p className="state-text">
        A case needs an identifiable patient, a reporter, a suspect drug and an adverse event. This document does not
        have all four, so there is nothing to review. The source text stays visible on the left.
      </p>
      {flags.length > 0 && (
        <ul className="flags" aria-label="Reasons recorded">
          {flags.map((f) => (
            <li key={f} className="flag">
              {f}
            </li>
          ))}
        </ul>
      )}
    </div>
  );
}
