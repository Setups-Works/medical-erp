import { phraseKey, setDictionary, type Dictionary } from "@marunthagam/ui";

const SOURCE = "en";

/** One column of the phrase book. `null`: English, or a language the book has no column for. */
export function readColumn(book: string, language: string): Dictionary | null {
  const [head = "", ...lines] = book.split("\n");
  const column = head.split("|").indexOf(language.toLowerCase());
  if (column < 1) return null;
  const words = new Map<string, string>();
  for (const line of lines) {
    const cells = line.split("|");
    if (cells[0] && cells[column]) words.set(phraseKey(cells[0]), cells[column]);
  }
  return words;
}

/** Makes this the screen language. The book loads only when it is needed; if it can't load, the screens stay in English. */
export async function activateLanguage(language: string): Promise<void> {
  const words = language.toLowerCase() === SOURCE ? null : await import("@/locales/phrases").then((m) => readColumn(m.PHRASES, language)).catch(() => null);
  setDictionary(words);
  document.documentElement.lang = words ? language.toLowerCase() : SOURCE;
}

export function resetLanguage(): void {
  setDictionary(null);
  document.documentElement.lang = SOURCE;
}
