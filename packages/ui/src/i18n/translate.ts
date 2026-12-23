/**
 * Screen languages (PLT-18, ADR-0025). The English text in the code is the key: `<Button>Save</Button>` shows the word the
 * dictionary has for "save", or the English when it has none. No dictionary (English) costs one check per element.
 */
export type Dictionary = ReadonlyMap<string, string>;

let words: Dictionary | null = null;

/** Set before anything is drawn in that language; what is already on screen changes only when it is drawn again. */
export function setDictionary(next: Dictionary | null): void {
  words = next;
}

/** Case and the two kinds of apostrophe make no difference to a phrase. */
export const phraseKey = (text: string) => text.trim().toLowerCase().replaceAll("’", "'");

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

const TEXT_PROPS = ["placeholder", "title", "aria-label", "alt"] as const;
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
