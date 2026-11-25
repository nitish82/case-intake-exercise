# UI design prompt

This is the prompt given to the AI (Claude Code) to design and build the review screen. It is reproduced in `NOTES.md`.

---

You are designing the review screen of a tool for drug-safety reviewers. A language model has read a report about a
patient who had a side effect from a medicine and filled in a set of fields. A reviewer must check every value against
the source document before the case is accepted. A wrong value that looks right is the worst outcome, so the screen
exists to make the risky values impossible to miss and every value quick to verify.

Who uses it: a trained reviewer who processes dozens of cases a day, on a laptop, for hours. They are fast readers.
They do not want decoration. They want to see where to look first.

Layout. Two panes side by side. Left: the document text, preserved exactly (line breaks and spacing), comfortable to
read, with the quotes that support extracted values marked in the text. Right: the fields, grouped under the catalog's
section headings, in catalog order. A slim top bar holds the document picker (id, title, number of cases, flags) and,
when a document has several cases, a case switcher. Both panes scroll on their own; the page itself does not.

Core interaction. Selecting a field highlights its quote or quotes in the document and scrolls the first one into view
with a short, gentle motion. Clicking a marked quote in the text selects its field. The selected field and its quotes
are strongly emphasised; the other quotes stay faintly marked so the reviewer sees what the model used.

Seeing risk at a glance. Each field shows its status and its confidence without reading: extracted values carry a
confidence marker (high, medium, low); unknown and conflict each have their own distinct treatment and are never mixed
up with a low-confidence value. Never rely on colour alone: pair colour with an icon and a word. Above the field list,
a summary strip counts conflicts, unknowns and low or medium confidence values; each count filters the list. The
reviewer can switch between all fields, the ones needing attention, and unknown ones.

Everything comes from the catalog. Field order, labels, sections and the control for each value come from the catalog
served by the API. A coded field shows its options as a select; a date field a date control; a multi-select field its
options as toggle chips; a string list as tags; numbers as numeric inputs. No field id appears anywhere in the UI source.
A new field in the catalog must appear in the UI without a code change.

States. Loading shows a calm skeleton, not a spinner. An error says what failed and offers a retry. A document with no
case looks intentional: it says that no case was found, shows the document's flags as the reason, and still shows the
document text.

Look and feel. Quiet and precise, like a good editor. One neutral palette with a single accent. Semantic colours only
for status and confidence, each with enough contrast for text. A clear type scale: a readable text face for the
document, a compact interface face for the fields, tabular numerals. Generous but consistent spacing on a 4px grid,
a clear hierarchy (document title, section heading, field label, value), subtle borders instead of heavy shadows.
Motion is short and purposeful (highlight scroll, filter change) and is turned off for people who prefer reduced
motion. Light and dark themes follow the system setting. Fully keyboard operable with visible focus.

Technical constraints. React 19 and TypeScript with strict checking, plain CSS with design tokens (no component
library needed), no field ids in source, offline tests with Vitest and Testing Library, `npx tsc --noEmit` passes.
