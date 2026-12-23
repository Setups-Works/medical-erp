"use client";

import { keepPreviousData, useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { api } from "@/lib/api";
import { keys } from "@/lib/query/keys";

export const EINVOICE_PAGE_SIZE = 25;
export type EInvoiceFilter = { status?: string; q?: string; from?: string; to?: string };

export const useEInvoices = (filter: EInvoiceFilter, page: number, enabled = true) =>
  useQuery({ queryKey: keys.eInvoices.list(filter, page), queryFn: () => api.get("/api/v1/gst/e-invoices", { query: { ...filter, page, size: EINVOICE_PAGE_SIZE } }), enabled, placeholderData: keepPreviousData });

/** Makes the e-invoices of the chosen invoices one by one; the answer says for each whether it worked. */
export function useMakeEInvoices() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (invoiceIds: string[]) => api.post("/api/v1/gst/e-invoices/generate", { body: { invoiceIds } }),
    onSettled: () => {
      void qc.invalidateQueries({ queryKey: keys.eInvoices.all });
      void qc.invalidateQueries({ queryKey: keys.wholesaleInvoice.all });
    },
  });
}
