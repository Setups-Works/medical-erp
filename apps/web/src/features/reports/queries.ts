"use client";

import { keepPreviousData, useQuery } from "@tanstack/react-query";
import type { Paths } from "@meno/api-client";
import { api } from "@/lib/api";
import { keys } from "@/lib/query/keys";

// ---------------------------------------------------------------- audit report (audit /api/v1/audit-events)

/** Filters as the API takes them (generated from the spec); undefined means "any". `to` is exclusive. */
export type AuditFilter = Omit<NonNullable<Paths["/api/v1/audit-events"]["get"]["parameters"]["query"]>, "page" | "size">;

export const AUDIT_PAGE_SIZE = 50;

/** People, kinds of record and actions for the filter bar; they change rarely. */
export const useAuditOptions = () => useQuery({ queryKey: keys.audit.options, queryFn: () => api.get("/api/v1/audit-events/options"), staleTime: 5 * 60_000 });

/** One page of entries, newest first. The previous page stays on screen while the next loads. */
export function useAuditEvents(filter: AuditFilter, page: number) {
  return useQuery({
    queryKey: keys.audit.list(filter, page),
    queryFn: () => api.get("/api/v1/audit-events", { query: { ...filter, page, size: AUDIT_PAGE_SIZE } }),
    placeholderData: keepPreviousData,
  });
}
