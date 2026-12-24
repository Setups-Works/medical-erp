"use client";

import { keepPreviousData, useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import type { Paths } from "@marunthagam/api-client";
import { api } from "@/lib/api";
import { keys } from "@/lib/query/keys";
import { fileNameFromDisposition } from "@/features/catalog/utils";
import { triggerBlobDownload } from "@/features/admin/imports/queries";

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

// ---------------------------------------------------------------- tamper-evident log, export and streaming (SEC-01, ADM-18)

/** Size of the chain, signed anchors and the nightly check's latest answer. */
export const useAuditIntegrity = (enabled = true) => useQuery({ queryKey: keys.audit.integrity, queryFn: () => api.get("/api/v1/audit-events/integrity"), enabled });

/** "Verify records": recomputes the whole chain now. Read-only; the answer comes back, nothing is stored. */
export const useVerifyAudit = () => useMutation({ mutationFn: () => api.post("/api/v1/audit-events/integrity/verify") });

export type AuditExportRequest = { format: "CSV" | "JSON"; from?: string; to?: string };

/** Downloads the log as a file; the download itself is written to the audit trail by the API. */
export function useExportAudit() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: async (req: AuditExportRequest) => {
      const res = await api.download("/api/v1/audit-events/export", { query: req });
      const name = fileNameFromDisposition(res.contentDisposition, req.format === "CSV" ? "audit-log.csv" : "audit-log.json");
      triggerBlobDownload(res.blob, name);
      return name;
    },
    onSuccess: () => qc.invalidateQueries({ queryKey: keys.audit.all }),
  });
}

export const useAuditStreams = (enabled = true) => useQuery({ queryKey: keys.audit.streams, queryFn: () => api.get("/api/v1/audit-stream-endpoints"), enabled, refetchInterval: 30_000 });

function useStreamMutation<TVars, TResult>(fn: (vars: TVars) => Promise<TResult>) {
  const qc = useQueryClient();
  return useMutation({ mutationFn: fn, onSuccess: () => qc.invalidateQueries({ queryKey: keys.audit.all }) });
}

export const useCreateAuditStream = () => useStreamMutation((body: { label: string; url: string }) => api.post("/api/v1/audit-stream-endpoints", { body }));

export const useUpdateAuditStream = () =>
  useStreamMutation(({ id, body }: { id: string; body: { label: string; url: string; enabled: boolean } }) => api.put("/api/v1/audit-stream-endpoints/{id}", { params: { id }, body }));

export const useRotateAuditStreamSecret = () => useStreamMutation((id: string) => api.post("/api/v1/audit-stream-endpoints/{id}/rotate-secret", { params: { id } }));

export const useDeleteAuditStream = () => useStreamMutation((id: string) => api.delete("/api/v1/audit-stream-endpoints/{id}", { params: { id } }));

// ---------------------------------------------------------------- purchase history, all suppliers (reporting, RPT-03)

export const PURCHASE_HISTORY_PAGE_SIZE = 25;

/** Filters as the API takes them; undefined means "any". `q` needs 2+ letters (the screen only sends it then). */
export type PurchaseHistoryFilter = { q?: string; status?: "POSTED" | "REVERSED"; from?: string; to?: string };

/** One page of purchase invoices with the totals of the whole filtered set. The previous page stays while the next loads. */
export function usePurchaseHistory(filter: PurchaseHistoryFilter, page: number, enabled = true) {
  return useQuery({
    queryKey: keys.reports.purchaseInvoices(filter, page),
    queryFn: () => api.get("/api/v1/reports/purchase", { query: { ...filter, page, size: PURCHASE_HISTORY_PAGE_SIZE } }),
    enabled,
    placeholderData: keepPreviousData,
  });
}

/** One page of what was bought, medicine by medicine (posted invoices only). */
export function usePurchaseHistoryItems(filter: Pick<PurchaseHistoryFilter, "from" | "to">, page: number, enabled: boolean) {
  return useQuery({
    queryKey: keys.reports.purchaseItems(filter, page),
    queryFn: () => api.get("/api/v1/reports/purchase/items", { query: { ...filter, page, size: PURCHASE_HISTORY_PAGE_SIZE } }),
    enabled,
    placeholderData: keepPreviousData,
  });
}

/** One page of what was bought, supplier by supplier (posted invoices only). */
export function usePurchaseHistorySuppliers(filter: Pick<PurchaseHistoryFilter, "from" | "to">, page: number, enabled: boolean) {
  return useQuery({
    queryKey: keys.reports.purchaseSuppliers(filter, page),
    queryFn: () => api.get("/api/v1/reports/purchase/suppliers", { query: { ...filter, page, size: PURCHASE_HISTORY_PAGE_SIZE } }),
    enabled,
    placeholderData: keepPreviousData,
  });
}

// ---------------------------------------------------------------- item-wise sales (reporting, RPT-02)

export const SALES_ITEMS_PAGE_SIZE = 25;

/** Filters as the API takes them; undefined means "any". `q` needs 2+ letters (the screen only sends it then). */
export type SalesItemsFilter = { q?: string; from?: string; to?: string };

/** One page of what sold, medicine by medicine (posted invoices only). The previous page stays while the next loads. */
export function useSalesItems(filter: SalesItemsFilter, page: number, enabled = true) {
  return useQuery({
    queryKey: keys.reports.salesItems(filter, page),
    queryFn: () => api.get("/api/v1/reports/sales/items", { query: { ...filter, page, size: SALES_ITEMS_PAGE_SIZE } }),
    enabled,
    placeholderData: keepPreviousData,
  });
}

// ---------------------------------------------------------------- batch-wise sales and traceability (reporting, RPT-14)

export const BATCH_SALES_PAGE_SIZE = 25;

/** Filters as the API takes them; undefined means "any". `q` needs 2+ letters (the screen only sends it then). */
export type BatchSalesFilter = { q?: string; from?: string; to?: string };

/** One page of what sold, batch by batch (posted invoices only). The previous page stays while the next loads. */
export function useBatchSales(filter: BatchSalesFilter, page: number, enabled = true) {
  return useQuery({
    queryKey: keys.reports.batchSales(filter, page),
    queryFn: () => api.get("/api/v1/reports/sales/batches", { query: { ...filter, page, size: BATCH_SALES_PAGE_SIZE } }),
    enabled,
    placeholderData: keepPreviousData,
  });
}

/** Who received one batch of one medicine (posted invoices only), newest invoice first. Only runs once a batch is picked. */
export function useBatchRecipients(batch: { itemId: string; batchNo: string } | null, range: Pick<BatchSalesFilter, "from" | "to">, page: number) {
  const filter = { itemId: batch?.itemId, batchNo: batch?.batchNo, ...range };
  return useQuery({
    queryKey: keys.reports.batchRecipients(filter, page),
    queryFn: () => api.get("/api/v1/reports/sales/batches/recipients", { query: { itemId: batch?.itemId ?? "", batchNo: batch?.batchNo ?? "", ...range, page, size: BATCH_SALES_PAGE_SIZE } }),
    enabled: batch !== null,
    placeholderData: keepPreviousData,
  });
}

// ---------------------------------------------------------------- discount report (reporting, RPT-15)

export const DISCOUNT_PAGE_SIZE = 25;

/** Filters as the API takes them; undefined means "any". `q` needs 2+ letters (the screen only sends it then). */
export type DiscountFilter = { q?: string; from?: string; to?: string };

/** One page of discount given, medicine by medicine (posted invoices only). The previous page stays while the next loads. */
export function useDiscountItems(filter: DiscountFilter, page: number, enabled: boolean) {
  return useQuery({
    queryKey: keys.reports.discountItems(filter, page),
    queryFn: () => api.get("/api/v1/reports/discounts/items", { query: { ...filter, page, size: DISCOUNT_PAGE_SIZE } }),
    enabled,
    placeholderData: keepPreviousData,
  });
}

/** One page of discount given, user by user (the user who made the bill). */
export function useDiscountUsers(filter: DiscountFilter, page: number, enabled: boolean) {
  return useQuery({
    queryKey: keys.reports.discountUsers(filter, page),
    queryFn: () => api.get("/api/v1/reports/discounts/users", { query: { ...filter, page, size: DISCOUNT_PAGE_SIZE } }),
    enabled,
    placeholderData: keepPreviousData,
  });
}

// ---------------------------------------------------------------- report downloads (RPT-16)

/**
 * The reports that can be downloaded as a file. The first group are their own `/export` endpoints; the second are the
 * list endpoints themselves, which answer `Accept: text/csv` with every row of the filter instead of one page.
 */
export type ReportExportPath =
  | "/api/v1/reports/agent-commission/export"
  | "/api/v1/reports/purchase/export/invoices"
  | "/api/v1/reports/purchase/export/items"
  | "/api/v1/reports/purchase/export/suppliers"
  | "/api/v1/reports/sales/export/items"
  | "/api/v1/reports/outstanding/groups/export"
  | "/api/v1/reports/exceptions/export"
  | "/api/v1/reports/groups/export"
  | "/api/v1/reports/payment-behaviour/export"
  | "/api/v1/reorder/suggestions/export"
  | "/api/v1/reports/profit/export"
  | "/api/v1/reports/profit/rates/export"
  | "/api/v1/reports/sales/export/register"
  | "/api/v1/reports/sales/export/bills"
  | "/api/v1/reports/sales/export/shifts"
  | "/api/v1/reports/sales/export/returns"
  | "/api/v1/reports/branches/export"
  | "/api/v1/finance/ledgers/customers/export"
  | "/api/v1/reports/sales/customers/export"
  | "/api/v1/reports/manufacturers/export"
  | "/api/v1/reports/staff-performance/export"
  | "/api/v1/reports/salesmen/export"
  | "/api/v1/reports/intelligence/customers/export"
  | "/api/v1/reports/intelligence/medicines/export"
  | "/api/v1/reports/sales-performance/export"
  | "/api/v1/finance/ledgers/suppliers/export"
  | "/api/v1/reports/discounts/export/items"
  | "/api/v1/reports/discounts/export/users"
  | "/api/v1/reports/sales/export/batches"
  | "/api/v1/reports/sales/export/batches/recipients"
  | "/api/v1/stock"
  | "/api/v1/stock/batches"
  | "/api/v1/stock/expiry"
  | "/api/v1/stock/expiry/suppliers"
  | "/api/v1/stock/low-stock"
  | "/api/v1/stock/non-moving"
  | "/api/v1/stock/fast-moving"
  | "/api/v1/stock/aging"
  | "/api/v1/stock/valuation"
  | "/api/v1/stock-statements";

export type ReportExportRequest = {
  path: ReportExportPath;
  /** The screen's own filters (no page, no size: a file holds every row). undefined values are left out. */
  query: Record<string, string | number | boolean | undefined>;
  /** Used only if the server sent no file name. */
  fallbackName: string;
};

/** Asks for the file first, JSON second, so a refusal (too many rows, bad filter) still arrives as a readable Problem. */
const CSV_ACCEPT = "text/csv, application/json;q=0.9, application/problem+json;q=0.9";

/** Downloads a report as a CSV file with the filters on screen. The API audits every download and refuses an over-long one (422). */
export function useReportExport() {
  return useMutation({
    mutationFn: async ({ path, query, fallbackName }: ReportExportRequest) => {
      const res = await api.download(path, { query, accept: CSV_ACCEPT });
      const name = fileNameFromDisposition(res.contentDisposition, fallbackName);
      triggerBlobDownload(res.blob, name);
      return name;
    },
  });
}
