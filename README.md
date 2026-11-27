# Case intake exercise

A language model reads reports about side effects of medicines and fills in the fields of a field catalog. Each value
carries the quote it came from and the position of that quote. A reviewer then checks every value against the source
document in a web screen.

- **Pipeline** (Java 21, Spring Boot 3.5): reads `documents/`, calls a model, writes `out/<ID>.json`.
- **API** (Spring Boot): serves the catalog, the documents and the committed outputs. No database.
- **Review UI** (React 19, TypeScript, Vite): document and fields side by side, quotes highlighted, and accept, reject
  and edit actions with keyboard shortcuts. Documents that describe the same case can be compared side by side.

Results, decisions and the checker output are in [NOTES.md](NOTES.md). A read-only demo of the review screen is online at
<https://case-intake-exercise.vercel.app/>.

## Requirements

JDK 21 and Node 20 or newer. The `.sh` scripts need a POSIX shell: Git Bash or WSL on Windows. `./mvnw` downloads
Maven itself and `npm install` fetches the UI dependencies, so the first run needs network. After that, nothing here
needs network or an API key.

## Start everything, no key needed

```bash
./start.sh
```

This builds the backend, installs the UI dependencies, and starts the API on <http://localhost:8080> and the UI on
<http://localhost:5173>. Open the UI address. It shows the committed outputs in `out/`. Stop with Ctrl+C.

Start the backend from the repository root: it finds `catalog/`, `documents/` and `out/` relative to where it runs
(override with `--app.catalog=`, `--app.documents=`, `--app.out=`).

## Add a document from the screen

Click **Add document** in the top bar, then choose a `.txt` or `.pdf` file or paste the report text, optionally give it an id
(left empty it becomes `U01`, `U02`, ...), and click **Add and open**. The server runs the same pipeline as the command line on it
(a PDF without text is read as an image first) and the new document opens for review, usually within 10 to 30 seconds.

This needs the model key in the terminal that starts the server, for example:

```bash
export ANTHROPIC_API_KEY=...        # PowerShell: $env:ANTHROPIC_API_KEY = "..."
./start.sh
```

Without a key, reviewing works as usual and the dialog explains how to enable adding. The key stays on the server and is never sent
to the browser. Added documents, their outputs and their recordings are written under `uploads/` (not committed), never into
`documents/`, `out/` or `fixtures/`, so `replay.sh` still reproduces the submitted outputs. They are marked "added" in the document picker.

## Online demo (read-only)

**Live: <https://case-intake-exercise.vercel.app/>**

A read-only copy of the review screen, with the committed results, can be hosted as static files, for example on **Vercel**,
which cannot run the Java backend. `npm run build:demo` builds the screen in read-only mode and writes what the API would answer
into `frontend/dist/data/`; `vercel.json` maps every `/api/...` address to those files. The demo shows all documents, quotes,
filters, the duplicate comparison and the original PDF of S03, but cannot save reviews or add documents (it has no backend and no key).

To deploy: import this repository in Vercel and keep the settings it reads from `vercel.json` (no environment variables needed).
To check the same thing locally first:

```bash
cd frontend && npm run build:demo && npm run serve:demo    # http://localhost:4173
```

## Host the full app (with Add document) on Render

The `Dockerfile` builds one service that serves the review screen and the API from one address, so reviewing and adding documents
both work online. `render.yaml` describes it for Render's free plan. To deploy:

1. On render.com choose **New → Blueprint** and connect this repository. Render reads `render.yaml`.
2. When asked, set **`ANTHROPIC_API_KEY`** (your Claude key) and **`APP_UPLOAD_PASSWORD`** (a password you choose).
3. Deploy. The first build takes several minutes.

Adding a document online asks for that password, so someone with the link cannot spend your model credits; reading and reviewing do
not. On the free plan the service sleeps when idle (the first request after that takes up to a minute), and documents added online and
review decisions are lost when it restarts, because the free plan has no lasting disk. The committed results are always there.

## Rebuild `out/` from the recordings, no key and no network

```bash
./replay.sh                      # uses catalog/field_catalog.json
./replay.sh path/to/catalog.json # replay against another catalog
```

`replay.sh` answers every model call from `fixtures/` and runs the full pipeline. The prompt is still built, but the
replay client ignores it and returns the recorded answer; parsing, catalog validation, quote location and output
writing all run. With a changed catalog, a
recorded value that no longer passes, and a field the recordings do not cover, come out `unknown` with a note that
says why.

## Run the pipeline with a key

Provider: **Anthropic Claude**, model **`claude-haiku-5-5`** by default (`--model` picks another Claude model). The key comes from the
`ANTHROPIC_API_KEY` environment variable. It is never read from a file or an option, and it is never written to `fixtures/`.
The model sits behind the `LlmClient` interface; `--provider claude` is the only provider in the code.

**What the committed `out/` and `fixtures/` came from.** Every output and recording comes from **Claude Haiku 5.5** (`claude-haiku-5-5`), including the reading of
the scanned S03 and the duplicate check. The pipeline was first built with Gemini, and a complete Gemini run scored the same; `NOTES.md` compares the two. The Gemini code was
removed afterwards and remains in the git history.
Replay does not depend on the provider: it only reads `fixtures/`.

```bash
export ANTHROPIC_API_KEY=...        # PowerShell: $env:ANTHROPIC_API_KEY = "..."
cd backend && ./mvnw -q package -DskipTests && cd ..
java -jar backend/target/caseintake.jar pipeline run                 # all documents
java -jar backend/target/caseintake.jar pipeline run --only D01,D02  # some documents
java -jar backend/target/caseintake.jar pipeline duplicates          # only the duplicate check, over out/
java -jar backend/target/caseintake.jar pipeline transcribe          # read image-only PDFs with a vision model
```

`pipeline run` reads `documents/` and `documents/stretch/`, then asks the model which documents describe the same case
and writes `out/duplicates.json`. A run limited with `--only` skips the duplicate check.

**Image-only PDFs (S03).** `pipeline transcribe` sends each PDF that has no text file to the model as an image and writes what it reads to
`documents/stretch/transcribed/<ID>.txt`, recording the exchange in `fixtures/<ID>-transcription.json` (which names the PDF sent and its
SHA-256, not its bytes). `pipeline run` then treats that text like any other document, so quote positions point into the transcription, and
adds the flag `transcribed_from_image` to its output. The UI shows a warning with a link to the original PDF, because a transcription can contain misreadings.
A PDF with no text file and no transcription is written as `unsupported_format` with no cases, and no model is called for it.
An existing transcription is not redone: delete the file to transcribe again. A text file that came with a document is never replaced by a transcription.

Options: `--catalog FILE --documents DIR --out DIR --fixtures DIR --only IDS --provider claude --model NAME --min-interval-ms N`.
Every request and response is recorded in `fixtures/<ID>.json`, and `out/` is rewritten.

The API limits requests per minute. The client waits between calls (1 second by default) and retries 429 and 5xx answers (Claude's 529 overload
included) with exponential backoff, honouring `Retry-After`. When it gives up, the error includes the provider's own explanation.

To add another provider, extend `HttpLlmClient` (it brings the retrying and the error reporting; a provider only builds its request and reads its answer)
and add a case in `PipelineCli`.

## Tests and checks

```bash
cd backend && ./mvnw test           # 111 tests, offline
cd frontend && npm test             # 60 tests, offline
cd frontend && npx tsc --noEmit     # type check
python tools/check.py --catalog catalog/field_catalog.json --answers answers --out out --docs documents
```

## API

| Method and path | Purpose |
|---|---|
| `GET /api/catalog` | The catalog the UI renders from |
| `GET /api/documents` | Id, title, number of cases, flags and review progress of each document |
| `GET /api/documents/{id}` | The document text, its extraction output and the reviewer's decisions so far |
| `GET /api/documents/{id}/reviews` | Just the reviewer's decisions (the screen polls this) |
| `GET /api/documents/{id}/original` | The document's original PDF, for checking a transcription against it |
| `GET /api/duplicates` | Groups of documents that describe the same case |
| `GET /api/settings` | Whether documents can be added from the screen, and with which model |
| `POST /api/documents` | Add a document: multipart form with `file` (.txt or .pdf) or `text`, and an optional `id` |
| `PATCH /api/documents/{id}/cases/{caseIndex}/fields/{fieldId}` | Record a decision: body `{"action":"accept"}`, `reject`, `clear`, or `{"action":"edit","value":...}` |

An edit is checked against the catalog and refused with the reason (HTTP 400) if the value is not valid.
The body may also carry `"basedOn"`, the `reviewed_at` of the decision the screen was showing (`""` if none): if the field has changed since,
the save is refused with HTTP 409 instead of overwriting another reviewer's decision. Decisions are
written to `reviews/<ID>.json`, never to `out/`, so reviewing does not change what the pipeline produced and
`replay.sh` still reproduces `out/`. `reviews/` is runtime data and is not committed.

## Reviewing

Select a field to see its quote highlighted. Click a highlighted quote to select its field.

| Key | Action |
|---|---|
| `J` / `K` (or arrow keys while a field is focused) | Next / previous field, in the order shown, following the active filter |
| `A` | Accept the selected field and move to the next |
| `R` | Reject the selected field and move to the next |
| `E` | Edit the selected field (`Enter` saves, `Esc` cancels) |

An edited value has a filled "Edited" badge and shows what the model said. Progress is shown per document and per case.
Several reviewers can use one server: saves do not overwrite each other, a clash on the same field is reported, and idle
screens pick up other reviewers' decisions every few seconds.
If a document has a duplicate, a "Possible duplicate of ..." button opens the two documents side by side with the fields that
match and the fields that differ.

## Layout

```
catalog/      field_catalog.json: the only definition of fields, types, options and validation
documents/    source texts (D01-D08, stretch/)
schema/       output schemas and an example
answers/      reference answers for D01, D02, D03, D05
fixtures/     recorded model exchanges, one file per document
out/          pipeline output, one file per document, and duplicates.json
reviews/      reviewer decisions written by the API at runtime (not committed)
uploads/      documents added from the screen, with their outputs and recordings (not committed)
backend/      Spring Boot: catalog/, llm/, pipeline/, web/
frontend/     React UI (scripts/ holds the static export for the online demo)
vercel.json   how Vercel builds and serves the read-only demo
Dockerfile    one container with the screen and the API, for hosting the full app
render.yaml   how Render runs that container and which secrets it asks for
docs/         the UI design prompt
```

## How the catalog drives everything

Add a field to `catalog/field_catalog.json` using an existing type (`string`, `integer`, `number`, `date`, `coded`,
`coded_multi`, `string_list`) and existing validation keys (`pattern`, `min`, `max`). The prompt, the validator, the
API and the UI all read the catalog, so the new field appears with no code change. After a live `pipeline run`, the
model fills it; under `replay.sh` it is `unknown` because nothing was recorded for it.
