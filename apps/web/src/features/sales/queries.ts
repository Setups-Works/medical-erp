"use client";

import { keepPreviousData, useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import type { DocumentMasterUpdateRequest, NewDocumentMasterRequest } from "@marunthagam/api-client";
import type { DocumentMasterKind } from "@marunthagam/validation";
import { api } from "@/lib/api";
import { keys } from "@/lib/query/keys";

/** Wholesale dashboard (DSH-03). Needs sales.wholesale.view; the API checks it. */
export const useWholesaleDashboard = () => useQuery({ queryKey: keys.wholesaleDashboard, queryFn: () => api.get("/api/v1/dashboard/wholesale") });

/** The five headline tiles of the Retail dashboard (DSH-02). Needs sales.dashboard.view; the API checks it. */
export const useRetailDashboard = () => useQuery({ queryKey: keys.sales.dashboard, queryFn: () => api.get("/api/v1/dashboard/retail") });

// ---------------------------------------------------------------- document masters (DOC-04)

export const MASTER_PAGE_SIZE = 50;

/** Filters as the screen holds them: a search text (name or code) and active / inactive. */
export type MasterFilter = { q?: string; active?: boolean };

/** One page of one kind of master (salesmen, transporters, terms-and-conditions, narrations, payment-modes). */
export function useDocumentMasters(kind: DocumentMasterKind, filter: MasterFilter, page: number) {
  return useQuery({
    queryKey: keys.sales.masterList(kind, filter, page),
    queryFn: () => api.get("/api/v1/document-masters/{kind}", { params: { kind }, query: { ...filter, page, size: MASTER_PAGE_SIZE } }),
    placeholderData: keepPreviousData,
  });
}

/** Documents pick from these lists later, so every list reloads after a change. */
function useMasterInvalidation() {
  const qc = useQueryClient();
  return () => qc.invalidateQueries({ queryKey: keys.sales.masters });
}

export function useCreateDocumentMaster(kind: DocumentMasterKind) {
  const done = useMasterInvalidation();
  return useMutation({ mutationFn: (body: NewDocumentMasterRequest) => api.post("/api/v1/document-masters/{kind}", { params: { kind }, body }), onSuccess: done });
}

/** Sends the version the master was read at as If-Match. Reloads also after a failed save: a 409 means it changed. */
export function useUpdateDocumentMaster(kind: DocumentMasterKind) {
  const done = useMasterInvalidation();
  return useMutation({
    mutationFn: ({ id, body, version }: { id: string; body: DocumentMasterUpdateRequest; version: number }) =>
      api.put("/api/v1/document-masters/{kind}/{id}", { params: { kind, id }, body, ifMatch: version }),
    onSettled: done,
  });
}

// ---------------------------------------------------------------- sales invoice list (sales /api/v1/sales/invoices, POS-20, read only)

export const SALES_INVOICE_PAGE_SIZE = 25;

/** Filters as the screen holds them (all optional; `q` is searched from 2 letters, dates are yyyy-MM-dd). */
export type SalesInvoiceFilter = { q?: string; status?: string; saleType?: "RETAIL" | "WHOLESALE"; partyId?: string; branchId?: string; from?: string; to?: string };

/** One page of sales invoices, newest first, with the summary of the whole filtered set. The previous page stays on screen while the next loads. */
export function useSalesInvoices(filter: SalesInvoiceFilter, page: number, enabled = true) {
  return useQuery({
    queryKey: keys.sales.invoices(filter, page),
    queryFn: () => api.get("/api/v1/sales/invoices", { query: { ...filter, page, size: SALES_INVOICE_PAGE_SIZE } }),
    placeholderData: keepPreviousData,
    enabled,
    retry: false,
  });
}

/** One sales invoice with its lines and totals (the details page). Not retried: a 404 or 403 is the answer, not a glitch. */
export const useSalesInvoice = (id: string | null) =>
  useQuery({ queryKey: keys.sales.invoice(id ?? ""), queryFn: () => api.get("/api/v1/sales/invoices/{id}", { params: { id: id ?? "" } }), enabled: Boolean(id), retry: false });

export type SalesPrintTemplateOption = { code: "THERMAL_2" | "THERMAL_3" | "A4" | "A5"; name: string; paperSize: string };

export const useSalesPrintOptions = () =>
  useQuery<SalesPrintTemplateOption[]>({
    queryKey: keys.sales.printOptions,
    queryFn: async () => {
      const rows = await api.get("/api/v1/sales/invoices/print-options");
      return rows.map((row) => ({
        code: (row.code ?? "A4") as SalesPrintTemplateOption["code"],
        name: row.name ?? row.code ?? "Invoice",
        paperSize: row.paperSize ?? "A4",
      }));
    },
  });

export type CreateSalesInvoiceLine = {
  itemId: string;
  batchId: string;
  qty: string;
  discountPct?: string;
  cashDiscountPct?: string;
  specialDiscountPct?: string;
  replacement?: boolean;
};

export type CreateSalesInvoiceBody = {
  partyId?: string;
  branchId: string;
  pharmacistId: string;
  saleType: "RETAIL" | "WHOLESALE";
  paymentMode?: string;
  printTemplate: "THERMAL_2" | "THERMAL_3" | "A4" | "A5";
  compositionScheme: boolean;
  tcsPct?: string;
  tcsAmount?: string;
  tdsPct?: string;
  tdsAmount?: string;
  lines: CreateSalesInvoiceLine[];
  charges?: { kind: string; amount: string }[];
};

export function useCreateSalesInvoice() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: ({ body, idempotencyKey }: { body: CreateSalesInvoiceBody; idempotencyKey: string }) =>
      api.post("/api/v1/sales/invoices", { body, idempotencyKey }),
    onSuccess: () => qc.invalidateQueries({ queryKey: keys.sales.all }),
  });
}

export function usePostSalesInvoice(_id?: string) {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: ({ id, version }: { id: string; version: number }) =>
      api.post("/api/v1/sales/invoices/{id}/post", { params: { id }, ifMatch: version }),
    onSettled: (_data, _error, variables) => Promise.all([
      qc.invalidateQueries({ queryKey: keys.sales.all }),
      qc.invalidateQueries({ queryKey: keys.sales.invoice(variables.id) }),
    ]),
  });
}

// ---------------------------------------------------------------- bill reprint (POS-10 / POS-25 / POS-27)

/** The invoice, letterhead, layouts, copies so far and the QR token for the print page. Not retried: a 404 or 422 is the answer. */
export const usePrintView = (id: string | null, enabled = true) =>
  useQuery({ queryKey: keys.sales.printView(id ?? ""), queryFn: () => api.get("/api/v1/sales/invoices/{id}/print", { params: { id: id ?? "" } }), enabled: Boolean(id) && enabled, retry: false });

/** Records one print and returns its copy number (1 = original). One Idempotency-Key per attempt, so a retry never counts a second reprint. */
export function usePrintInvoice(id: string) {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: ({ template, idempotencyKey }: { template: string; idempotencyKey: string }) =>
      api.post("/api/v1/sales/invoices/{id}/prints", { params: { id }, body: { template }, idempotencyKey }),
    onSuccess: () => qc.invalidateQueries({ queryKey: keys.sales.printView(id) }),
  });
}

/** Audit only: which bill lines got a label. Patient and dose text stay on this screen. */
export function useRecordLabelPrint(id: string) {
  return useMutation({ mutationFn: (lineNos: number[]) => api.post("/api/v1/sales/invoices/{id}/label-prints", { params: { id }, body: { lineNos } }) });
}

/** The public page behind the invoice QR: no sign-in. Not retried: "not found" is the answer. */
export const useInvoiceVerification = (token: string | null) =>
  useQuery({ queryKey: keys.sales.verification(token ?? ""), queryFn: () => api.get("/api/v1/public/invoice-verification/{token}", { params: { token: token ?? "" } }), enabled: Boolean(token), retry: false });
