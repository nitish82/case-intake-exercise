// Writes what the backend API would answer, for the committed results, as static files in dist/data/.
// Used by the read-only online demo (`npm run build:demo`): vercel.json maps each /api/... address to one of these files,
// so the same screen runs with no Java server and no model key. Reviews are always empty in the demo.
import { copyFileSync, existsSync, mkdirSync, readdirSync, readFileSync, writeFileSync } from 'node:fs';
import { dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';

const repo = join(dirname(fileURLToPath(import.meta.url)), '..', '..');
const target = join(repo, 'frontend', 'dist', 'data');
const DUPLICATES = 'duplicates.json';
const NO_TEXT_TITLE = '(no text: image-only PDF)';
const HEADER_LINES_TO_SCAN = 15;
const SUBJECT_PREFIXES = ['subject:', 're:'];

const readJson = (file) => JSON.parse(readFileSync(file, 'utf8'));
const write = (relative, value) => {
  const file = join(target, relative);
  mkdirSync(dirname(file), { recursive: true });
  writeFileSync(file, JSON.stringify(value));
};

/** Same rule as the backend's DocumentTitle: the subject line if there is one, else the first non-empty line. */
function titleOf(text) {
  if (text.trim() === '') return NO_TEXT_TITLE;
  const lines = text.split(/\r?\n/);
  for (const line of lines.slice(0, HEADER_LINES_TO_SCAN)) {
    const stripped = line.trim();
    const prefix = SUBJECT_PREFIXES.find((p) => stripped.toLowerCase().startsWith(p) && stripped.length > p.length);
    if (prefix) return stripped.slice(prefix.length).trim();
  }
  return (lines.find((l) => l.trim() !== '') ?? '').trim();
}

/** Same search order as the backend: a text that came with the document, else a model's transcription of its PDF. */
function textOf(id) {
  const docs = join(repo, 'documents');
  const folders = [docs, join(docs, 'stretch'), join(docs, 'transcribed'), join(docs, 'stretch', 'transcribed')];
  const file = folders.map((f) => join(f, `${id}.txt`)).find(existsSync);
  return file ? readFileSync(file, 'utf8') : '';
}

const catalog = readJson(join(repo, 'catalog', 'field_catalog.json'));
const outDir = join(repo, 'out');
const ids = readdirSync(outDir)
  .filter((f) => f.endsWith('.json') && f !== DUPLICATES)
  .map((f) => f.slice(0, -'.json'.length))
  .sort();

const summaries = [];
for (const id of ids) {
  const extraction = readJson(join(outDir, `${id}.json`));
  const text = textOf(id);
  write(`documents/${id}.json`, { id, text, extraction, reviews: { cases: {} } });
  summaries.push({
    id,
    title: titleOf(text),
    caseCount: extraction.cases.length,
    flags: extraction.flags ?? [],
    reviewedFields: 0,
    totalFields: extraction.cases.length * catalog.fields.length,
    added: false,
  });
}

write('catalog.json', catalog);
write('documents.json', summaries);
write('duplicates.json', existsSync(join(outDir, DUPLICATES)) ? readJson(join(outDir, DUPLICATES)) : { groups: [] });
write('reviews.json', { cases: {} });
const model = summaries.length ? readJson(join(outDir, `${ids[0]}.json`)).model ?? 'the model' : 'the model';
write('settings.json', { addDocuments: false, model, passwordRequired: false });

// Originals, so the "original PDF" link of a transcribed document works.
for (const folder of [join(repo, 'documents'), join(repo, 'documents', 'stretch')]) {
  for (const file of readdirSync(folder).filter((f) => f.endsWith('.pdf'))) {
    mkdirSync(join(target, 'original'), { recursive: true });
    copyFileSync(join(folder, file), join(target, 'original', file));
  }
}

console.log(`Exported ${summaries.length} documents to ${target}`);
