"use client";

import { useEffect } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { api } from "@/lib/api";
import { keys } from "@/lib/query/keys";
import { useSessionUser } from "@/lib/session";
import { languageHold } from "@/stores/counterLock";

// ---------------------------------------------------------------- my language (PLT-18)

export const useMyLanguage = () => useQuery({ queryKey: keys.myLanguage, queryFn: () => api.get("/api/v1/me/language"), staleTime: 5 * 60_000 });

export function useSetMyLanguage() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (language: string | null) => api.put("/api/v1/me/language", { body: { language: language ?? undefined } }),
    onSuccess: (mine) => {
      languageHold.set(null);
      qc.setQueryData(keys.myLanguage, mine);
    },
  });
}

const cacheKey = (userId: string) => `meno.language.${userId}`;

/** The language in force: the server's answer, or until it comes the last one this person had on this computer. */
export function useLanguageCode(): string {
  const mine = useMyLanguage().data?.language;
  const userId = useSessionUser()?.id;
  useEffect(() => {
    if (!mine || !userId || languageHold.get()) return;
    try {
      window.localStorage.setItem(cacheKey(userId), mine);
    } catch {
      /* storage full or blocked: the server is asked next time */
    }
  }, [mine, userId]);
  const held = languageHold.get();
  if (held) return held;
  if (mine) return mine;
  try {
    return (userId && window.localStorage.getItem(cacheKey(userId))) || "en";
  } catch {
    return "en";
  }
}
