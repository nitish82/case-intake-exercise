import { describe, expect, it } from 'vitest';
import { flagText } from './flags';
import { splitByQuotes } from './highlight';
import { countRisks, matchesFilter, needsAttention, riskOf } from './risk';

describe('splitByQuotes', () => {
  it('returns plain text when there are no spans', () => {
    expect(splitByQuotes('hello', [])).toEqual([{ text: 'hello', keys: [] }]);
  });

  it('marks a span and keeps the text around it', () => {
    const segments = splitByQuotes('a rash began', [{ key: 'k', start: 2, end: 6 }]);
    expect(segments.map((s) => s.text)).toEqual(['a ', 'rash', ' began']);
    expect(segments.map((s) => s.keys)).toEqual([[], ['k'], []]);
  });

  it('counts positions in code points, not UTF-16 units', () => {
    // The emoji is one code point but two UTF-16 units.
    const segments = splitByQuotes('😀 fever', [{ key: 'k', start: 2, end: 7 }]);
    expect(segments.find((s) => s.keys.length > 0)?.text).toBe('fever');
  });

  it('reports every span covering an overlapping piece', () => {
    const segments = splitByQuotes('abcdef', [
      { key: 'one', start: 0, end: 4 },
      { key: 'two', start: 2, end: 6 },
    ]);
    expect(segments.map((s) => [s.text, s.keys])).toEqual([
      ['ab', ['one']],
      ['cd', ['one', 'two']],
      ['ef', ['two']],
    ]);
  });

  it('ignores spans outside the text', () => {
    expect(splitByQuotes('abc', [{ key: 'k', start: 10, end: 20 }])).toEqual([{ text: 'abc', keys: [] }]);
  });
});

describe('risk', () => {
  it('classifies results', () => {
    expect(riskOf({ status: 'conflict' })).toBe('conflict');
    expect(riskOf({ status: 'unknown' })).toBe('unknown');
    expect(riskOf({ status: 'extracted', confidence: 'medium' })).toBe('medium');
    expect(riskOf({ status: 'extracted' })).toBe('low');
  });

  it('treats conflict, low and medium as needing attention, but not unknown or high', () => {
    expect(needsAttention('conflict')).toBe(true);
    expect(needsAttention('low')).toBe(true);
    expect(needsAttention('medium')).toBe(true);
    expect(needsAttention('unknown')).toBe(false);
    expect(needsAttention('high')).toBe(false);
  });

  it('counts and filters', () => {
    const results = [
      { status: 'extracted' as const, confidence: 'high' as const },
      { status: 'extracted' as const, confidence: 'low' as const },
      { status: 'unknown' as const },
      { status: 'conflict' as const },
    ];
    expect(countRisks(results)).toEqual({ conflict: 1, unknown: 1, low: 1, medium: 0, high: 1 });
    expect(results.filter((r) => matchesFilter('attention', r))).toHaveLength(2);
    expect(results.filter((r) => matchesFilter('unknown', r))).toHaveLength(1);
    expect(results.filter((r) => matchesFilter('all', r))).toHaveLength(4);
  });
});

describe('flagText', () => {
  it('turns pipeline codes into readable labels', () => {
    expect(flagText('no_adverse_event')).toEqual({ label: 'No adverse event' });
    expect(flagText('transcribed_from_image')).toEqual({ label: 'Read from a scanned image' });
    expect(flagText('unsupported_format')).toEqual({ label: 'Could not be read' });
  });

  it('keeps an explanation given after a colon as detail', () => {
    expect(flagText('embedded_instruction_ignored: the email asks to set the outcome to recovered')).toEqual({
      label: 'Embedded instruction ignored',
      detail: 'The email asks to set the outcome to recovered',
    });
  });

  it('makes an unknown code readable and leaves a plain sentence alone', () => {
    expect(flagText('age_conflict: header says 54')).toEqual({ label: 'Age conflict', detail: 'Header says 54' });
    expect(flagText('image-only PDF')).toEqual({ label: 'image-only PDF' });
  });
});
