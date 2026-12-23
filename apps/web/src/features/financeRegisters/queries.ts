"use client";

import { useQuery, useQueryClient } from "@tanstack/react-query";
import { api } from "@/lib/api";
import { keys } from "@/lib/query/keys";

export const useTaxSections = () => useQuery({ queryKey: keys.financeRegisters("sections"), queryFn: () => api.get("/api/v1/accounting/tax-sections") });
export const useTaxDeductions = () => useQuery({ queryKey: keys.financeRegisters("deductions"), queryFn: () => api.get("/api/v1/accounting/tax-deductions") });
export const useAssets = () => useQuery({ queryKey: keys.financeRegisters("assets"), queryFn: () => api.get("/api/v1/accounting/assets") });
export const useLoans = () => useQuery({ queryKey: keys.financeRegisters("loans"), queryFn: () => api.get("/api/v1/accounting/loans") });
export const useCashForecast = (weeks: string) => useQuery({ queryKey: keys.financeRegisters(`forecast-${weeks}`), queryFn: () => api.get("/api/v1/reports/cash-forecast", { query: { weeks: Number(weeks) } }) });

/** Runs a write, then refreshes the registers and the books. */
export function useRefresh() {
  const client = useQueryClient();
  return async <T,>(write: Promise<T>) => {
    const result = await write;
    await client.invalidateQueries({ queryKey: keys.financeRegisters() });
    await client.invalidateQueries({ queryKey: keys.books.all });
    return result;
  };
}
