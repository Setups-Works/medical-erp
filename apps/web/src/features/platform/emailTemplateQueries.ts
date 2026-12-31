"use client";

import { keepPreviousData, useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import type { EmailTemplateDraftValues, EmailLayoutValues } from "@marunthagam/validation";
import { platformApi } from "@/lib/platformApi";
import { keys } from "@/lib/query/keys";

const PATH = "/api/v1/platform/email-templates";

const body = (v: EmailTemplateDraftValues) => ({ ...v, buttonLabel: v.buttonLabel || undefined });

export const useEmailTemplates = (enabled: boolean) => useQuery({ queryKey: keys.platform.emailTemplates, queryFn: () => platformApi.get(PATH), enabled });

/** The finished email for a draft that passes the checks; the last one stays on screen while the next loads. */
export const useEmailPreview = (code: string, draft: EmailTemplateDraftValues | null, layoutVersion: number) =>
  useQuery({
    queryKey: keys.platform.emailPreview(code, draft, layoutVersion),
    queryFn: () => platformApi.post(`${PATH}/{code}/preview`, { params: { code }, body: body(draft!) }),
    enabled: draft !== null,
    placeholderData: keepPreviousData,
  });

function useRefresh() {
  const qc = useQueryClient();
  return () => Promise.all([qc.invalidateQueries({ queryKey: keys.platform.emailTemplates }), qc.invalidateQueries({ queryKey: keys.platform.changes })]);
}

/** Sends the version it was read at as If-Match; a 409 refreshes the list. */
export function useSaveEmailTemplate() {
  const refresh = useRefresh();
  return useMutation({
    mutationFn: ({ code, version, values }: { code: string; version: number; values: EmailTemplateDraftValues }) =>
      platformApi.put(`${PATH}/{code}`, { params: { code }, body: body(values), ifMatch: version }),
    onSettled: refresh,
  });
}

export function useResetEmailTemplate() {
  const refresh = useRefresh();
  return useMutation({
    mutationFn: ({ code, version }: { code: string; version: number }) => platformApi.post(`${PATH}/{code}/reset`, { params: { code }, ifMatch: version }),
    onSettled: refresh,
  });
}

export const useSendTestEmail = () =>
  useMutation({
    mutationFn: ({ code, to, values }: { code: string; to: string; values: EmailTemplateDraftValues }) =>
      platformApi.post(`${PATH}/{code}/test`, { params: { code }, body: { to, draft: body(values) } }),
  });

export function useSaveEmailLayout() {
  const refresh = useRefresh();
  return useMutation({
    mutationFn: ({ version, values }: { version: number; values: EmailLayoutValues }) =>
      platformApi.put(`${PATH}/layout`, { body: { ...values, supportEmail: values.supportEmail ?? undefined }, ifMatch: version }),
    onSettled: refresh,
  });
}
