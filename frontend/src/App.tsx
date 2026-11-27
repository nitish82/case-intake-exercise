import { useCallback, useEffect, useMemo, useState } from 'react';
import { api, ApiError } from './api';
import { AddDocumentDialog } from './components/AddDocumentDialog';
import { CompareView } from './components/CompareView';
import { DocumentPane } from './components/DocumentPane';
import { FieldPanel } from './components/FieldPanel';
import { ErrorState, NoCaseState, Skeleton } from './components/States';
import { TopBar } from './components/TopBar';
import { READ_ONLY } from './config';
import { useLoad } from './hooks';
import { countReviewed, reviewOf, sameReviews, visibleFieldIds, withReview } from './lib/fields';
import type { QuoteSpan } from './lib/highlight';
import type { Filter } from './lib/risk';
import type { DocumentDetail, DocumentSummary, Reviews } from './types';

const NO_REVIEWS: Reviews = { cases: {} };

/** The pipeline's flag for a document whose text is a model's transcription of an image-only PDF. */
const TRANSCRIBED_FLAG = 'transcribed_from_image';

/** How often the screen looks for decisions other reviewers have made on the open document. */
const REVIEW_POLL_MS = 8000;

/** Keys that are typed into a control, where a shortcut letter must not be taken as a command. */
function isTypingTarget(target: EventTarget | null): boolean {
  const el = target as HTMLElement | null;
  if (!el) return false;
  // A read-only value box (a field shown, not being edited) takes focus when clicked, but nothing can be typed into it,
  // so the shortcuts must keep working there.
  if ((el.tagName === 'INPUT' || el.tagName === 'TEXTAREA') && (el as HTMLInputElement).readOnly) return false;
  return el.tagName === 'INPUT' || el.tagName === 'SELECT' || el.tagName === 'TEXTAREA' || el.isContentEditable;
}

export function App({ readOnly = READ_ONLY }: { readOnly?: boolean } = {}) {
  const [catalog, reloadCatalog] = useLoad(api.catalog, 'catalog');
  const [documents, reloadDocuments] = useLoad(api.documents, 'documents');
  // Duplicates are a bonus: if they fail to load, the screen works without the banner.
  const [duplicates] = useLoad(api.duplicates, 'duplicates');
  // Whether a document can be added from the screen; if this fails to load, the dialog simply says it cannot.
  const [addSettings] = useLoad(api.settings, 'settings');
  const [adding, setAdding] = useState(false);
  const [selectedId, setSelectedId] = useState<string | null>(null);

  // Open the first document once the list is known.
  useEffect(() => {
    if (documents.state === 'ready' && selectedId === null) {
      setSelectedId(documents.data[0]?.id ?? null);
    }
  }, [documents, selectedId]);

  const [detail, reloadDetail] = useLoad<DocumentDetail | null>(
    () => (selectedId ? api.document(selectedId) : Promise.resolve(null)),
    `document:${selectedId}`,
  );

  const [caseIndex, setCaseIndex] = useState(0);
  const [selectedFieldId, setSelectedFieldId] = useState<string | null>(null);
  const [filter, setFilter] = useState<Filter>('all');
  const [edited, setEdited] = useState<{ documentId: string; reviews: Reviews } | null>(null);
  const [progress, setProgress] = useState<Record<string, { reviewed: number; total: number }>>({});
  const [editingFieldId, setEditingFieldId] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);
  const [reviewError, setReviewError] = useState<{ fieldId: string; message: string } | null>(null);
  const [compareId, setCompareId] = useState<string | null>(null);

  const openDocument = (id: string) => {
    setSelectedId(id);
    setCaseIndex(0);
    setSelectedFieldId(null);
    setEditingFieldId(null);
    setReviewError(null);
    setCompareId(null);
  };

  const detailData = detail.state === 'ready' ? detail.data : null;

  // The server's decisions arrive with the document and are what is shown until this reviewer acts or a refresh brings
  // newer ones. They are derived here, not copied into state by an effect, so a decision already made never flashes
  // as "undecided" while the document loads.
  const reviews: Reviews = detailData
    ? edited?.documentId === detailData.id
      ? edited.reviews
      : detailData.reviews
    : NO_REVIEWS;
  const updateReviews = useCallback(
    (change: (current: Reviews) => Reviews) => {
      if (!detailData) return;
      setEdited((prev) => ({
        documentId: detailData.id,
        reviews: change(prev?.documentId === detailData.id ? prev.reviews : detailData.reviews),
      }));
    },
    [detailData],
  );

  const cases = detailData?.extraction.cases ?? [];
  const activeCase = cases[caseIndex];
  const catalogData = catalog.state === 'ready' ? catalog.data : null;

  const spans: QuoteSpan[] = useMemo(() => {
    if (!activeCase) return [];
    return Object.entries(activeCase.fields).flatMap(([fieldId, result]) =>
      (result.provenance ?? []).map((p) => ({ key: fieldId, start: p.start, end: p.end })),
    );
  }, [activeCase]);

  const visibleIds = useMemo(
    () => (catalogData && activeCase ? visibleFieldIds(catalogData, activeCase, filter) : []),
    [catalogData, activeCase, filter],
  );

  /** Loads the decisions the server holds now and shows them, with the progress they imply. */
  const refreshReviews = useCallback(
    async (documentId: string) => {
      try {
        const fresh = await api.reviews(documentId);
        if (documentId !== detailData?.id) return; // The reviewer moved to another document meanwhile.
        updateReviews((current) => (sameReviews(current, fresh) ? current : fresh));
        if (catalogData) {
          setProgress((prev) => ({
            ...prev,
            [documentId]: {
              reviewed: countReviewed(fresh, catalogData),
              total: prev[documentId]?.total ?? cases.length * catalogData.fields.length,
            },
          }));
        }
      } catch {
        // A missed refresh is harmless: the next one, or the next save, will catch up.
      }
    },
    [catalogData, cases.length, detailData, updateReviews],
  );

  // Other reviewers may be working on the same document: pick up their decisions while this reviewer is idle.
  useEffect(() => {
    if (!detailData) return undefined;
    const timer = setInterval(() => {
      if (document.visibilityState === 'hidden' || busy || editingFieldId) return;
      void refreshReviews(detailData.id);
    }, REVIEW_POLL_MS);
    return () => clearInterval(timer);
  }, [detailData, busy, editingFieldId, refreshReviews]);

  const submitReview = useCallback(
    async (fieldId: string, action: 'accept' | 'reject' | 'edit' | 'clear', value?: unknown): Promise<boolean> => {
      if (!detailData) return false;
      setBusy(true);
      setReviewError(null);
      // Say which decision this screen is showing, so a change made by someone else in the meantime is not overwritten.
      const basedOn = reviewOf(reviews, caseIndex, fieldId)?.reviewed_at ?? '';
      try {
        const result = await api.review({ documentId: detailData.id, caseIndex, fieldId, action, value, basedOn });
        updateReviews((current) => withReview(current, caseIndex, fieldId, result.review));
        setProgress((prev) => ({
          ...prev,
          [detailData.id]: { reviewed: result.reviewedFields, total: result.totalFields },
        }));
        return true;
      } catch (error: unknown) {
        if (error instanceof ApiError && error.status === 409) {
          // Someone else decided this field first. Show their decision, not ours.
          await refreshReviews(detailData.id);
        }
        setReviewError({ fieldId, message: error instanceof Error ? error.message : "Your change couldn't be saved. Please try again." });
        return false;
      } finally {
        setBusy(false);
      }
    },
    [detailData, caseIndex, reviews, refreshReviews, updateReviews],
  );

  /** Moves the selection through the fields as listed on screen, stopping at either end. */
  const move = useCallback(
    (delta: number) => {
      if (visibleIds.length === 0) return;
      const at = selectedFieldId ? visibleIds.indexOf(selectedFieldId) : -1;
      const next = at < 0 ? (delta > 0 ? 0 : visibleIds.length - 1) : Math.min(visibleIds.length - 1, Math.max(0, at + delta));
      setSelectedFieldId(visibleIds[next] ?? null);
    },
    [visibleIds, selectedFieldId],
  );

  /** Accept or reject, then go on to the next field so a reviewer can work down the list. */
  const decide = useCallback(
    async (fieldId: string, action: 'accept' | 'reject') => {
      const saved = await submitReview(fieldId, action);
      if (saved) {
        const at = visibleIds.indexOf(fieldId);
        const next = visibleIds[at + 1];
        if (at >= 0 && next) setSelectedFieldId(next);
      }
    },
    [submitReview, visibleIds],
  );

  const saveEdit = useCallback(
    async (fieldId: string, value: unknown) => {
      if (await submitReview(fieldId, 'edit', value)) setEditingFieldId(null);
    },
    [submitReview],
  );

  useEffect(() => {
    const onKey = (event: KeyboardEvent) => {
      if (event.ctrlKey || event.metaKey || event.altKey || compareId || adding || editingFieldId || busy) return;
      if (isTypingTarget(event.target)) return;
      const inFieldList = !!(event.target as HTMLElement | null)?.closest?.('.field-list');
      switch (event.key) {
        case 'j':
          event.preventDefault();
          move(1);
          break;
        case 'k':
          event.preventDefault();
          move(-1);
          break;
        case 'ArrowDown':
        case 'ArrowUp':
          // Arrow keys keep scrolling the document; they move between fields only from the field list.
          if (inFieldList) {
            event.preventDefault();
            move(event.key === 'ArrowDown' ? 1 : -1);
          }
          break;
        case 'a':
        case 'r':
          if (selectedFieldId && !readOnly) {
            event.preventDefault();
            void decide(selectedFieldId, event.key === 'a' ? 'accept' : 'reject');
          }
          break;
        case 'e':
          if (selectedFieldId && !readOnly) {
            event.preventDefault();
            setReviewError(null);
            setEditingFieldId(selectedFieldId);
          }
          break;
        default:
      }
    };
    window.addEventListener('keydown', onKey);
    return () => window.removeEventListener('keydown', onKey);
  }, [move, decide, selectedFieldId, editingFieldId, compareId, adding, busy, readOnly]);

  const failed = [catalog, documents, detail].find((l) => l.state === 'error');
  const loading = [catalog, documents, detail].some((l) => l.state === 'loading');
  const retry = () => {
    reloadCatalog();
    reloadDocuments();
    reloadDetail();
  };

  const docList: DocumentSummary[] = documents.state === 'ready' ? documents.data : [];
  const title = docList.find((d) => d.id === selectedId)?.title ?? '';
  const progressOf = (d: DocumentSummary) => progress[d.id] ?? { reviewed: d.reviewedFields, total: d.totalFields };

  const group =
    selectedId && duplicates.state === 'ready'
      ? duplicates.data.groups.find((g) => g.document_ids.includes(selectedId))
      : undefined;
  const duplicate = group ? { ids: group.document_ids.filter((id) => id !== selectedId), reason: group.reason } : null;

  const [otherDocument] = useLoad<DocumentDetail | null>(
    () => (compareId ? api.document(compareId) : Promise.resolve(null)),
    `compare:${compareId}`,
  );

  return (
    <div className="app">
      <TopBar
        documents={docList}
        selectedId={selectedId}
        onSelectDocument={openDocument}
        cases={cases}
        caseIndex={caseIndex}
        onSelectCase={(i) => {
          setCaseIndex(i);
          setSelectedFieldId(null);
          setEditingFieldId(null);
        }}
        progressOf={progressOf}
        duplicate={duplicate}
        onCompare={setCompareId}
        onAdd={readOnly ? null : () => setAdding(true)}
      />

      {readOnly && (
        <p className="demo-banner" role="note">
          Read-only demo: you can browse every report and its extracted fields, but reviewing and adding reports are turned off.
        </p>
      )}

      {failed && failed.state === 'error' ? (
        <main className="main main-single">
          <ErrorState message={failed.message} onRetry={retry} />
        </main>
      ) : loading || !detailData || !catalogData ? (
        <main className="main main-single">
          <Skeleton />
        </main>
      ) : (
        <main className="main">
          <DocumentPane
            title={`${detailData.id} · ${title}`}
            originalUrl={
              detailData.extraction.flags?.includes(TRANSCRIBED_FLAG)
                ? `/api/documents/${encodeURIComponent(detailData.id)}/original`
                : null
            }
            text={detailData.text}
            spans={spans}
            activeKey={selectedFieldId}
            onSelectKey={setSelectedFieldId}
          />
          <section className="side-pane" aria-label="Extracted fields">
            {activeCase ? (
              <FieldPanel
                catalog={catalogData}
                caseResult={activeCase}
                caseIndex={caseIndex}
                reviews={reviews}
                readOnly={readOnly}
                selectedFieldId={selectedFieldId}
                editingFieldId={editingFieldId}
                busy={busy}
                error={reviewError}
                onSelect={setSelectedFieldId}
                onAccept={(id) => void decide(id, 'accept')}
                onReject={(id) => void decide(id, 'reject')}
                onClear={(id) => void submitReview(id, 'clear')}
                onStartEdit={(id) => {
                  setReviewError(null);
                  setSelectedFieldId(id);
                  setEditingFieldId(id);
                }}
                onSaveEdit={(id, value) => void saveEdit(id, value)}
                onCancelEdit={() => {
                  setEditingFieldId(null);
                  setReviewError(null);
                }}
                filter={filter}
                onFilter={setFilter}
              />
            ) : (
              <NoCaseState flags={detailData.extraction.flags ?? []} />
            )}
          </section>
        </main>
      )}

      {adding && (
        <AddDocumentDialog
          settings={
            addSettings.state === 'ready'
              ? addSettings.data
              : { addDocuments: false, model: 'the model', passwordRequired: false }
          }
          onAdded={(result) => {
            setAdding(false);
            reloadDocuments();
            openDocument(result.id);
          }}
          onClose={() => setAdding(false)}
        />
      )}

      {compareId && catalogData && detailData && group && otherDocument.state === 'ready' && otherDocument.data && (
        <CompareView
          catalog={catalogData}
          current={detailData}
          other={otherDocument.data}
          group={group}
          onClose={() => setCompareId(null)}
        />
      )}
    </div>
  );
}
