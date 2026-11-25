import { useEffect, useMemo, useState } from 'react';
import { api } from './api';
import { DocumentPane } from './components/DocumentPane';
import { FieldPanel } from './components/FieldPanel';
import { ErrorState, NoCaseState, Skeleton } from './components/States';
import { TopBar } from './components/TopBar';
import { useLoad } from './hooks';
import type { QuoteSpan } from './lib/highlight';
import type { Filter } from './lib/risk';
import type { DocumentDetail } from './types';

export function App() {
  const [catalog, reloadCatalog] = useLoad(api.catalog, 'catalog');
  const [documents, reloadDocuments] = useLoad(api.documents, 'documents');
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

  const openDocument = (id: string) => {
    setSelectedId(id);
    setCaseIndex(0);
    setSelectedFieldId(null);
  };

  const detailData = detail.state === 'ready' ? detail.data : null;
  const cases = detailData?.extraction.cases ?? [];
  const activeCase = cases[caseIndex];

  const spans: QuoteSpan[] = useMemo(() => {
    if (!activeCase) return [];
    return Object.entries(activeCase.fields).flatMap(([fieldId, result]) =>
      (result.provenance ?? []).map((p) => ({ key: fieldId, start: p.start, end: p.end })),
    );
  }, [activeCase]);

  const failed = [catalog, documents, detail].find((l) => l.state === 'error');
  const loading = [catalog, documents, detail].some((l) => l.state === 'loading');
  const retry = () => {
    reloadCatalog();
    reloadDocuments();
    reloadDetail();
  };

  const docList = documents.state === 'ready' ? documents.data : [];
  const title = docList.find((d) => d.id === selectedId)?.title ?? '';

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
        }}
      />

      {failed && failed.state === 'error' ? (
        <main className="main main-single">
          <ErrorState message={failed.message} onRetry={retry} />
        </main>
      ) : loading || !detailData || catalog.state !== 'ready' ? (
        <main className="main main-single">
          <Skeleton />
        </main>
      ) : (
        <main className="main">
          <DocumentPane
            title={`${detailData.id} · ${title}`}
            text={detailData.text}
            spans={spans}
            activeKey={selectedFieldId}
            onSelectKey={setSelectedFieldId}
          />
          <section className="side-pane" aria-label="Extracted fields">
            {activeCase ? (
              <FieldPanel
                catalog={catalog.data}
                caseResult={activeCase}
                selectedFieldId={selectedFieldId}
                onSelect={setSelectedFieldId}
                filter={filter}
                onFilter={setFilter}
              />
            ) : (
              <NoCaseState flags={detailData.extraction.flags ?? []} />
            )}
          </section>
        </main>
      )}
    </div>
  );
}
