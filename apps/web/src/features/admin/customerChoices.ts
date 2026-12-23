"use client";

import { useQuery } from "@tanstack/react-query";
import { api } from "@/lib/api";
import { keys } from "@/lib/query/keys";

/** Active customers matching the typed text, for a picker (first page of 100). */
export function useCustomerChoices(search: string): { value: string; label: string }[] {
  const q = useQuery({ queryKey: [...keys.retention, "customers", search], queryFn: () => api.get("/api/v1/customers", { query: { q: search || undefined, active: true, page: 0, size: 100 } }) });
  return (q.data?.items ?? []).map((c) => ({ value: c.id ?? "", label: c.name ?? "" }));
}
