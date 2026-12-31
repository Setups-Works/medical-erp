"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import type { DiscountLimitRequest } from "@marunthagam/api-client";
import { api } from "@/lib/api";
import { keys } from "@/lib/query/keys";

// ---------------------------------------------------------------- business settings (tenancy /settings, PLT-13)

/** Every setting, grouped, with the current value, what it allows and the version to send back as If-Match. */
export const useSettings = (enabled = true) => useQuery({ queryKey: keys.settings, queryFn: () => api.get("/api/v1/settings"), enabled });

/** Saves only the keys that changed; the answer is the whole page again, which replaces the cached one. */
export function useSaveSettings() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: ({ values, version }: { values: Record<string, string>; version: number }) => api.put("/api/v1/settings", { body: { values }, ifMatch: version }),
    onSuccess: (page) => {
      qc.setQueryData(keys.settings, page);
      // The new-return form asks these whether a return without the bill is allowed (RET-09).
      return qc.invalidateQueries({ queryKey: keys.sales.returnOptions });
    },
  });
}

// ---------------------------------------------------------------- discount limit per role (identity /admin/roles, PLT-13)

export const useDiscountLimits = (enabled = true) => useQuery({ queryKey: keys.roles.discountLimits, queryFn: () => api.get("/api/v1/admin/roles/discount-limits"), enabled });

export function useSetDiscountLimit() {
  const qc = useQueryClient();
  return useMutation({
    // null clears the limit; springdoc types the field as a plain number, hence the assertion.
    mutationFn: ({ code, pct, version }: { code: string; pct: number | null; version: number }) =>
      api.put("/api/v1/admin/roles/{code}/discount-limit", { params: { code }, body: { maxDiscountPct: pct } as DiscountLimitRequest, ifMatch: version }),
    onSuccess: () => qc.invalidateQueries({ queryKey: keys.roles.discountLimits }),
  });
}
