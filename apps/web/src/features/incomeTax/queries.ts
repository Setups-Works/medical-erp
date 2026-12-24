"use client";

import { keepPreviousData, useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import type { AdvanceTaxEstimateRequest, AdvanceTaxPaymentRequest } from "@marunthagam/api-client";
import { api } from "@/lib/api";
import { keys } from "@/lib/query/keys";

// ---------------------------------------------------------------- income-tax overview (ACX-10)

/** Without a year or PAN the server chooses: the current tax year and the main company's PAN. */
export const useIncomeTax = (pan: string | undefined, taxYear: number | undefined, enabled: boolean) =>
  useQuery({ queryKey: keys.incomeTax.one(pan, taxYear), queryFn: () => api.get("/api/v1/accounting/income-tax", { query: { pan, taxYear } }), placeholderData: keepPreviousData, enabled });

/** Every write answers with the overview, but the default view and the named one are the same data, so both are read again. */
function useWrite<V, R>(mutationFn: (v: V) => Promise<R>) {
  const qc = useQueryClient();
  return useMutation({ mutationFn, onSettled: () => qc.invalidateQueries({ queryKey: keys.incomeTax.all }) });
}

export const useSaveTaxEstimate = () =>
  useWrite(({ version, ...body }: AdvanceTaxEstimateRequest & { version?: number }) => api.put("/api/v1/accounting/income-tax/estimate", { body, ifMatch: version }));
export const useAddTaxPayment = () => useWrite((body: AdvanceTaxPaymentRequest) => api.post("/api/v1/accounting/income-tax/payments", { body }));
export const useRemoveTaxPayment = () => useWrite((id: string) => api.delete("/api/v1/accounting/income-tax/payments/{id}", { params: { id } }));
