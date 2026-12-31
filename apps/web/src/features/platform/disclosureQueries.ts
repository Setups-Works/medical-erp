"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import type { DisclosureCreditValues } from "@marunthagam/validation";
import { platformApi } from "@/lib/platformApi";
import { keys } from "@/lib/query/keys";

const PATH = "/api/v1/platform/security/disclosure-credits";

/** The hall of fame as staff see it, published or not. */
export const useDisclosureCredits = () => useQuery({ queryKey: keys.platform.disclosureCredits, queryFn: () => platformApi.get(PATH) });

/** Also refreshes the change log, and the public page (a published credit shows there). */
function useRefresh() {
  const qc = useQueryClient();
  return () => Promise.all([qc.invalidateQueries({ queryKey: keys.platform.security }), qc.invalidateQueries({ queryKey: keys.platform.changes }), qc.invalidateQueries({ queryKey: keys.disclosure.policy })]);
}

const body = (v: DisclosureCreditValues) => ({ ...v, reporterLink: v.reporterLink || undefined, fixedOn: v.fixedOn || undefined });

export function useCreateDisclosureCredit() {
  const refresh = useRefresh();
  return useMutation({ mutationFn: (v: DisclosureCreditValues) => platformApi.post(PATH, { body: body(v) }), onSuccess: refresh });
}

/** Sends the version it was read at as If-Match; a 409 refreshes the list. */
export function useUpdateDisclosureCredit() {
  const refresh = useRefresh();
  return useMutation({
    mutationFn: ({ id, version, values }: { id: string; version: number; values: DisclosureCreditValues }) =>
      platformApi.put(`${PATH}/{id}`, { params: { id }, body: body(values), ifMatch: version }),
    onSettled: refresh,
  });
}
