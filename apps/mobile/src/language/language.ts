import { readColumn, setDictionary, SOURCE_LANGUAGE } from "@marunthagam/ui/i18n";
import { PHRASES } from "@marunthagam/ui/phrases";
import { useMutation, useQuery } from "@tanstack/react-query";
import { api } from "@/api/client";
import { queryClient } from "@/api/queryClient";
import { remembered } from "@/api/remembered";
import { languageStore } from "@/api/secureStore";
import { session, useSession } from "@/api/session";
import { saveCopy, withCopy } from "@/offline/copies";
import { APP_PHRASES } from "./phrases";

const KEY = ["my-language"];
const ask = withCopy("language", (signal) => api.get("/api/v1/me/language", { signal }));

/** The language a person sees the app in (PLT-18): their own choice, else the business's. */
export const useMyLanguage = () => useQuery({ queryKey: KEY, queryFn: ask, enabled: useSession().status === "signedIn", staleTime: 5 * 60_000 });

/** `null` goes back to the business's language. */
export const useSetMyLanguage = () =>
  useMutation({
    mutationFn: (language: string | null) => api.put("/api/v1/me/language", { body: { language: language ?? undefined } }),
    onSuccess: async (data) => {
      await saveCopy("language", data);
      queryClient.setQueryData(KEY, { data, savedAt: null });
    },
  });

type Seen = { person: string; code: string } | null;
/** What this person saw last, so that the app opens in it, with or without a connection. */
const seen = remembered<Seen>(languageStore, null, (saved) => (saved && typeof saved === "object" && "person" in saved && "code" in saved ? { person: String(saved.person), code: String(saved.code) } : null));
export const openLanguage = seen.open;

export function rememberLanguage(code: string) {
  const person = session.get().person?.id;
  const before = seen.get();
  if (person && (before?.person !== person || before.code !== code)) seen.set({ person, code });
}

/** The language to draw in now. The sign-in screens are in English: the next person may read another language. */
export function useLanguageCode(): string {
  const { person } = useSession();
  const last = seen.use();
  const mine = useMyLanguage().data?.data.language;
  if (!person) return SOURCE_LANGUAGE;
  return (mine ?? (last?.person === person.id ? last.code : SOURCE_LANGUAGE)).toLowerCase();
}

let drawn = SOURCE_LANGUAGE;
/** What is drawn after this is in that language. */
export function speak(code: string) {
  if (code === drawn) return;
  drawn = code;
  const shared = readColumn(PHRASES, code);
  setDictionary(shared && new Map([...shared, ...(readColumn(APP_PHRASES, code) ?? [])]));
}
