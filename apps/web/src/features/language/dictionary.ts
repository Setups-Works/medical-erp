import { readColumn, setDictionary, SOURCE_LANGUAGE } from "@marunthagam/ui";

/** Makes this the screen language. The book loads only when it is needed; if it can't load, the screens stay in English. */
export async function activateLanguage(language: string): Promise<void> {
  const words = language.toLowerCase() === SOURCE_LANGUAGE ? null : await import("@marunthagam/ui/phrases").then((m) => readColumn(m.PHRASES, language)).catch(() => null);
  setDictionary(words);
  document.documentElement.lang = words ? language.toLowerCase() : SOURCE_LANGUAGE;
}

export function resetLanguage(): void {
  setDictionary(null);
  document.documentElement.lang = SOURCE_LANGUAGE;
}
