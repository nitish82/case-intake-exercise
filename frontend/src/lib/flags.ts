/**
 * Document flags are codes written by the pipeline (and sometimes the model adds an explanation after a colon).
 * The screen shows a short readable label, with any explanation available on hover.
 */

const KNOWN: Record<string, string> = {
  no_adverse_event: 'No adverse event',
  no_patient_identified: 'No patient identified',
  unsupported_format: 'Could not be read',
  transcribed_from_image: 'Read from a scanned image',
  multiple_patients: 'Several patients',
  possible_duplicate: 'Possible duplicate',
  embedded_instruction_ignored: 'Embedded instruction ignored',
  prompt_injection_ignored: 'Embedded instruction ignored',
};

export interface FlagText {
  label: string;
  /** The explanation given with the flag, if any. */
  detail?: string;
}

function sentenceCase(code: string): string {
  const words = code.replace(/[_-]+/g, ' ').trim();
  return words.charAt(0).toUpperCase() + words.slice(1);
}

export function flagText(flag: string): FlagText {
  const colon = flag.indexOf(':');
  const code = (colon >= 0 ? flag.slice(0, colon) : flag).trim();
  const detail = colon >= 0 ? flag.slice(colon + 1).trim() : undefined;
  // A flag that is a sentence rather than a code (spaces, no underscores) is shown as it is.
  if (colon < 0 && /\s/.test(code) && !code.includes('_')) {
    return { label: code };
  }
  const label = KNOWN[code.toLowerCase()] ?? sentenceCase(code);
  return detail ? { label, detail: detail.charAt(0).toUpperCase() + detail.slice(1) } : { label };
}
