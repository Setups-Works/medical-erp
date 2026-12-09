"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { api } from "@/lib/api";
import { keys } from "@/lib/query/keys";

const k = keys.emailSettings;

/** This business's email settings (NTF-02). Needs notification.email.view; the API checks it. */
export const useEmailSettings = () => useQuery({ queryKey: k.all, queryFn: () => api.get("/api/v1/email-settings") });

export type EmailSettingsInput = { enabled: boolean; senderName: string | null; replyTo: string | null; invoices: boolean; reports: boolean; alerts: boolean };

/** Sends the version the settings were read at as If-Match (0 when never saved). */
export function useSaveEmailSettings() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: ({ version, ...b }: EmailSettingsInput & { version: number }) =>
      api.put("/api/v1/email-settings", { body: { ...b, senderName: b.senderName ?? undefined, replyTo: b.replyTo ?? undefined }, ifMatch: version }),
    // Also after a failed save: a 409 means the settings changed under us, so the form should see the new version.
    onSettled: () => qc.invalidateQueries({ queryKey: k.all }),
  });
}

export const useSendTestEmail = () => useMutation({ mutationFn: (to: string) => api.post("/api/v1/email-settings/test", { body: { to } }) });
