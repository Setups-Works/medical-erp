/**
 * Screen languages (PLT-18, ADR-0025). The English text in the code is the key: `<Button>Save</Button>` shows the word the
 * dictionary has for "save", or the English when it has none. No dictionary (English) costs one check per element.
 */
export type Dictionary = ReadonlyMap<string, string>;

/** The language the screens are written in. */
export const SOURCE_LANGUAGE = "en";

let words: Dictionary | null = null;

/** Set before anything is drawn in that language; what is already on screen changes only when it is drawn again. */
export function setDictionary(next: Dictionary | null): void {
  words = next;
}

/** Case and the two kinds of apostrophe make no difference to a phrase. */
export const phraseKey = (text: string) => text.trim().toLowerCase().replaceAll("’", "'");

/** One column of a phrase book (phrases.ts). `null`: English, or a language the book has no column for. */
export function readColumn(book: string, language: string): Dictionary | null {
  const [head = "", ...lines] = book.split("\n");
  const column = head.split("|").indexOf(language.toLowerCase());
  if (column < 1) return null;
  const found = new Map<string, string>();
  for (const line of lines) {
    const cells = line.split("|");
    if (cells[0] && cells[column]) found.set(phraseKey(cells[0]), cells[column]);
  }
  return found;
}

export function translate(text: string): string {
  if (!words) return text;
  const phrase = text.trim();
  if (!phrase || INITIALS.test(phrase)) return text;
  let found = words.get(phraseKey(phrase));
  if (found === undefined) {
    // "Overdue 12": a label with its count.
    const counted = /^(.*\D) (\d+)$/.exec(phrase);
    const label = counted?.[1] && words.get(phraseKey(counted[1]));
    if (label) found = `${label} ${counted[2]}`;
  }
  const shown = found;
  return shown === undefined ? text : text.replace(phrase, () => shown);
}

/** The last two are the phone app's. */
const TEXT_PROPS = ["placeholder", "title", "aria-label", "alt", "accessibilityLabel", "accessibilityHint"] as const;
/** "TO" in the account circle is somebody's initials, not the word "to". */
const INITIALS = /^[A-Z]{1,3}$/;
const RAW = new Set<unknown>(["script", "style", "textarea"]);

/** The same props with their text translated; the same object when there is nothing to change. `translate="no"` leaves an element alone. */
export function translateProps<P>(type: unknown, props: P): P {
  if (!words || !props || typeof props !== "object" || RAW.has(type)) return props;
  const source = props as Record<string, unknown>;
  if (source.translate === "no") return props;
  const changed: Record<string, unknown> = {};
  for (const name of TEXT_PROPS) {
    const value = source[name];
    if (typeof value === "string") {
      const text = translate(value);
      if (text !== value) changed[name] = text;
    }
  }
  const children = source.children;
  if (typeof children === "string") {
    const text = translate(children);
    if (text !== children) changed.children = text;
  } else if (Array.isArray(children) && children.some((c) => typeof c === "string" && translate(c) !== c)) {
    changed.children = children.map((c: unknown) => (typeof c === "string" ? translate(c) : c));
  }
  return Object.keys(changed).length > 0 ? ({ ...source, ...changed } as P) : props;
}
