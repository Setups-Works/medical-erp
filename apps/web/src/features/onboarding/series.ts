import { SERIES_MAX_LENGTH } from "@marunthagam/validation";
import { seriesLength } from "@/features/admin/utils";

/** How many digits a suggested series starts with; fewer when the prefix leaves less room. */
const SUGGESTED_PADDING = 5;
const PREFIX_MAX = 4;

export type SeriesSuggestion = { docType: string; label: string; prefix: string };

/** A short prefix from the document type's code: the code itself when short, else its initials. */
function basePrefix(code: string): string {
  const clean = code.toUpperCase();
  const words = clean.split(/[^A-Z0-9]+/).filter(Boolean);
  const text = clean.length <= PREFIX_MAX || words.length < 2 ? words.join("") : words.map((w) => w[0]).join("");
  return text.slice(0, PREFIX_MAX);
}

/** One editable suggestion per document type without a series; no prefix repeats one already in use, in this branch or in `usedPrefixes` of the others. */
export function suggestSeries(types: { code?: string; label?: string }[], existing: { docType?: string; prefix?: string }[], usedPrefixes: readonly string[] = []): SeriesSuggestion[] {
  const have = new Set(existing.map((s) => s.docType));
  const taken = new Set([...existing.map((s) => s.prefix ?? ""), ...usedPrefixes].map((p) => p.toUpperCase()));
  const out: SeriesSuggestion[] = [];
  for (const t of types) {
    if (!t.code || have.has(t.code)) continue;
    const base = basePrefix(t.code);
    let prefix = base;
    for (let n = 2; taken.has(prefix); n++) prefix = `${base.slice(0, PREFIX_MAX - String(n).length)}${n}`;
    taken.add(prefix);
    out.push({ docType: t.code, label: t.label ?? t.code, prefix });
  }
  return out;
}

export function suggestedPadding(prefix: string, max: number = SERIES_MAX_LENGTH): number {
  let padding = SUGGESTED_PADDING;
  while (padding > 1 && seriesLength(prefix, padding) > max) padding--;
  return padding;
}
