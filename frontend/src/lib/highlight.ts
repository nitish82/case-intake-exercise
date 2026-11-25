/**
 * Splits document text into pieces for rendering, given quote spans. Offsets from the backend are Unicode code
 * points (not UTF-16 units), so the text is handled as an array of code points.
 */

export interface QuoteSpan {
  key: string;
  start: number;
  end: number;
}

export interface Segment {
  text: string;
  /** Keys of every span that covers this piece, in input order. Empty for plain text. */
  keys: string[];
}

export function splitByQuotes(text: string, spans: QuoteSpan[]): Segment[] {
  const points = Array.from(text);
  const length = points.length;
  const valid = spans
    .map((s) => ({ ...s, start: Math.max(0, s.start), end: Math.min(length, s.end) }))
    .filter((s) => s.end > s.start);

  const boundaries = new Set<number>([0, length]);
  valid.forEach((s) => {
    boundaries.add(s.start);
    boundaries.add(s.end);
  });
  const cuts = [...boundaries].sort((a, b) => a - b);

  const segments: Segment[] = [];
  for (let i = 0; i < cuts.length - 1; i++) {
    const from = cuts[i] as number;
    const to = cuts[i + 1] as number;
    if (to <= from) continue;
    const keys = valid.filter((s) => s.start <= from && s.end >= to).map((s) => s.key);
    segments.push({ text: points.slice(from, to).join(''), keys });
  }
  return segments;
}
