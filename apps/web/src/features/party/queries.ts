"use client";

import { keepPreviousData, useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import type { CustomerContactRequest, PartyCreateRequest } from "@marunthagam/api-client";
import { api } from "@/lib/api";
import { keys } from "@/lib/query/keys";
import { usePickList } from "@/hooks/usePickList";
import { triggerBlobDownload } from "@/features/admin/imports/queries";
import { fileNameFromDisposition } from "@/features/catalog/utils";

// ---------------------------------------------------------------- supplier list (party /api/v1/suppliers, PTY-01)

export const SUPPLIER_PAGE_SIZE = 25;

/** Filters as the screen holds them: a search text and whether inactive ones show (undefined = all). */
export type SupplierFilter = { q?: string; active?: boolean };

/** One page of suppliers. The previous page stays on screen while the next loads (no flicker while typing). */
export function useSuppliers(filter: SupplierFilter, page: number) {
  return useQuery({
    queryKey: keys.party.suppliers(filter, page),
    queryFn: () => api.get("/api/v1/suppliers", { query: { ...filter, page, size: SUPPLIER_PAGE_SIZE } }),
    placeholderData: keepPreviousData,
  });
}

/** Suppliers to choose from in a `SearchPicker`: all of them until something is typed. */
export const useSupplierPick = (text: string, filter: Omit<SupplierFilter, "q"> = { active: true }) =>
  usePickList({ key: [...keys.party.all, "supplierPick", filter], text, fetchPage: (q, page, size) => api.get("/api/v1/suppliers", { query: { ...filter, q, page, size } }) });

const ALL_PAGE_SIZE = 200;

/** Every active supplier, for a plain dropdown. */
export const useAllSuppliers = () =>
  useQuery({
    queryKey: [...keys.party.all, "allSuppliers"],
    queryFn: async () => {
      const page = (n: number) => api.get("/api/v1/suppliers", { query: { active: true, page: n, size: ALL_PAGE_SIZE } });
      const first = await page(0);
      const rest = await Promise.all(Array.from({ length: Math.max(0, (first.totalPages ?? 1) - 1) }, (_, i) => page(i + 1)));
      return { items: [first, ...rest].flatMap((p) => p.items ?? []) };
    },
    staleTime: 60_000,
  });

/** One supplier's profile (Supplier details, PTY-01). A 404 means unknown, not a supplier, or not this pharmacy's. */
export const useSupplier = (id: string) =>
  useQuery({ queryKey: keys.party.supplier(id), queryFn: () => api.get("/api/v1/suppliers/{id}", { params: { id } }), enabled: Boolean(id) });

// ---------------------------------------------------------------- customer list (party /api/v1/customers, PTY-02 / PTY-03)

export const CUSTOMER_PAGE_SIZE = 25;

/** Filters as the screen holds them: search text, CUSTOMER or RETAILER (undefined = both), active (undefined = all). */
export type CustomerFilter = { q?: string; type?: "CUSTOMER" | "RETAILER"; active?: boolean };

/** One page of customers and retailers. The previous page stays on screen while the next loads. */
export function useCustomers(filter: CustomerFilter, page: number) {
  return useQuery({
    queryKey: keys.party.customers(filter, page),
    queryFn: () => api.get("/api/v1/customers", { query: { ...filter, page, size: CUSTOMER_PAGE_SIZE } }),
    placeholderData: keepPreviousData,
  });
}

/** Customers and retailers to choose from in a `SearchPicker`: all of them until something is typed. */
export const useCustomerPick = (text: string, filter: Omit<CustomerFilter, "q"> = { active: true }) =>
  usePickList({ key: [...keys.party.all, "customerPick", filter], text, fetchPage: (q, page, size) => api.get("/api/v1/customers", { query: { ...filter, q, page, size } }) });

/** One customer or retailer's profile (Customer details, PTY-02). A 404 means unknown, not a customer, or not this pharmacy's. */
export const useCustomer = (id: string) =>
  useQuery({ queryKey: keys.party.customer(id), queryFn: () => api.get("/api/v1/customers/{id}", { params: { id } }), enabled: Boolean(id) });

// ---------------------------------------------------------------- Add supplier / Add customer (PTY-01/02/03, PTY-16 to PTY-19, PTY-24)

/** Option lists of the two forms: types, GST registration types with their GSTIN rule, contact / address / licence kinds, states. */
export const usePartyOptions = () =>
  useQuery({ queryKey: keys.party.options, queryFn: () => api.get("/api/v1/party-options"), staleTime: 10 * 60_000 });

/** Creates the supplier with its contacts, addresses and licences; the lists refresh on success. */
export function useAddSupplier() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (body: PartyCreateRequest) => api.post("/api/v1/suppliers", { body }),
    onSuccess: () => qc.invalidateQueries({ queryKey: keys.party.all }),
  });
}

/** Creates the customer or retailer (the type decides which). */
export function useAddCustomer() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (body: PartyCreateRequest) => api.post("/api/v1/customers", { body }),
    onSuccess: () => qc.invalidateQueries({ queryKey: keys.party.all }),
  });
}

/** POS-31: corrects a customer's name, mobile and billing address. Bills already made don't change. */
export function useChangeCustomerContact(id: string) {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: ({ body, version }: { body: CustomerContactRequest; version: number }) => api.put("/api/v1/customers/{id}/contact", { params: { id }, body, ifMatch: version }),
    onSuccess: () => qc.invalidateQueries({ queryKey: keys.party.all }),
  });
}

// ---------------------------------------------------------------- supplier purchase register (reporting, RPT-03)

export const PURCHASE_PAGE_SIZE = 25;

/** Date range (yyyy-MM-dd, either may be empty) and, for invoices, POSTED or REVERSED (undefined = both). */
export type PurchaseFilter = { from?: string; to?: string; status?: "POSTED" | "REVERSED" };

/** One page of a supplier's purchase invoices with the totals of the posted ones. The previous page stays while the next loads. */
export function useSupplierPurchases(supplierId: string, filter: PurchaseFilter, page: number) {
  return useQuery({
    queryKey: keys.reports.supplierPurchases(supplierId, filter, page),
    queryFn: () => api.get("/api/v1/reports/purchase/suppliers/{supplierId}/invoices", { params: { supplierId }, query: { ...filter, page, size: PURCHASE_PAGE_SIZE } }),
    enabled: Boolean(supplierId),
    placeholderData: keepPreviousData,
  });
}

/** One page of what was bought from a supplier, item by item (posted invoices only). */
export function useSupplierPurchaseItems(supplierId: string, filter: Pick<PurchaseFilter, "from" | "to">, page: number, enabled: boolean) {
  return useQuery({
    queryKey: keys.reports.supplierPurchaseItems(supplierId, filter, page),
    queryFn: () => api.get("/api/v1/reports/purchase/suppliers/{supplierId}/items", { params: { supplierId }, query: { ...filter, page, size: PURCHASE_PAGE_SIZE } }),
    enabled: Boolean(supplierId) && enabled,
    placeholderData: keepPreviousData,
  });
}

// ---------------------------------------------------------------- supplier ledger (reporting read, PTY-06)

export const LEDGER_PAGE_SIZE = 50;

/** Date range (yyyy-MM-dd, either may be empty) and a branch id (undefined = all branches). */
export type LedgerFilter = { from?: string; to?: string; branchId?: string };

/**
 * One page of a supplier's ledger: entries with a running balance, totals, ageing, the branch choices and the API's notes
 * (the first note says payments are included, which the screen shows as its banner). The previous page stays
 * while the next loads.
 */
export function useSupplierLedger(supplierId: string, filter: LedgerFilter, page: number) {
  return useQuery({
    queryKey: keys.party.supplierLedger(supplierId, filter, page),
    queryFn: () => api.get("/api/v1/suppliers/{supplierId}/ledger", { params: { supplierId }, query: { ...filter, page, size: LEDGER_PAGE_SIZE } }),
    enabled: Boolean(supplierId),
    placeholderData: keepPreviousData,
  });
}

// ---------------------------------------------------------------- customer ledger (reporting read, PTY-06 customer side)

/**
 * One page of a customer's ledger: entries with a running balance, totals, the branch choices and the API's notes (the first
 * note says receipts are not recorded, which the screen shows as its banner). The previous page stays while the next loads.
 */
export function useCustomerLedger(customerId: string, filter: LedgerFilter, page: number) {
  return useQuery({
    queryKey: keys.party.customerLedger(customerId, filter, page),
    queryFn: () => api.get("/api/v1/customers/{customerId}/ledger", { params: { customerId }, query: { ...filter, page, size: LEDGER_PAGE_SIZE } }),
    enabled: Boolean(customerId),
    placeholderData: keepPreviousData,
  });
}

// ---------------------------------------------------------------- supplier outstanding (reporting read, PTY-06 + ACC-09)

export const OUTSTANDING_PAGE_SIZE = 50;

/** As-of date (yyyy-MM-dd, empty = today) and a branch id (undefined = all branches). */
export type OutstandingFilter = { asOf?: string; branchId?: string };

/**
 * One page of a supplier's open bills with their age, plus totals and ageing over every open bill, the branch choices and the
 * API's notes (the first note says payments are included, which the screen shows as its banner). The previous page
 * stays while the next loads.
 */
export function useSupplierOutstanding(supplierId: string, filter: OutstandingFilter, page: number) {
  return useQuery({
    queryKey: keys.party.supplierOutstanding(supplierId, filter, page),
    queryFn: () => api.get("/api/v1/suppliers/{supplierId}/outstanding", { params: { supplierId }, query: { ...filter, page, size: OUTSTANDING_PAGE_SIZE } }),
    enabled: Boolean(supplierId),
    placeholderData: keepPreviousData,
  });
}

// ---------------------------------------------------------------- customer outstanding (reporting read, PTY-06 + ACC-09)

/**
 * One page of a customer's open invoices with their age, plus totals and ageing over every open invoice, the branch choices and
 * the API's notes (the first note says receipts are not recorded, which the screen shows as its banner). The previous page stays
 * while the next loads.
 */
export function useCustomerOutstanding(customerId: string, filter: OutstandingFilter, page: number, enabled = true) {
  return useQuery({
    queryKey: keys.party.customerOutstanding(customerId, filter, page),
    queryFn: () => api.get("/api/v1/customers/{customerId}/outstanding", { params: { customerId }, query: { ...filter, page, size: OUTSTANDING_PAGE_SIZE } }),
    enabled: enabled && Boolean(customerId),
    placeholderData: keepPreviousData,
  });
}

// ---------------------------------------------------------------- finance ledgers: receivables and payables (PTY-06)

export const BALANCES_PAGE_SIZE = 25;
export type BalancesFilter = { q: string; asOf: string; overdueOnly: boolean };

/** Every customer who owes (receivables) or supplier we owe (payables), largest first, with ageing. */
export function usePartyBalances(kind: "customers" | "suppliers", f: BalancesFilter, page: number, enabled: boolean) {
  const query = { q: f.q || undefined, asOf: f.asOf || undefined, overdueOnly: f.overdueOnly || undefined, page, size: BALANCES_PAGE_SIZE };
  return useQuery({
    queryKey: keys.party.balances(kind, f.q, f.asOf, f.overdueOnly, page),
    queryFn: () => (kind === "customers" ? api.get("/api/v1/finance/ledgers/customers", { query }) : api.get("/api/v1/finance/ledgers/suppliers", { query })),
    enabled,
    placeholderData: keepPreviousData,
  });
}

// ---------------------------------------------------------------- supplier price list (purchase, PTY-11)

export const PRICE_PAGE_SIZE = 25;

/** One page of a supplier's price list: medicines with an agreed rate or bought from it. Previous page stays while the next loads. */
export function useSupplierPrices(supplierId: string, q: string | undefined, page: number) {
  return useQuery({
    queryKey: keys.purchase.supplierPrices(supplierId, { q }, page),
    queryFn: () => api.get("/api/v1/suppliers/{supplierId}/prices", { params: { supplierId }, query: { q, page, size: PRICE_PAGE_SIZE } }),
    enabled: Boolean(supplierId),
    placeholderData: keepPreviousData,
  });
}

/** Creates the agreed rate, or changes it when `version` (the row's current one, sent as If-Match) is given. */
export function useSetAgreedRate(supplierId: string) {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: ({ itemId, agreedRate, version }: { itemId: string; agreedRate: string; version?: number }) =>
      api.put("/api/v1/suppliers/{supplierId}/prices/{itemId}", { params: { supplierId, itemId }, body: { agreedRate }, ifMatch: version }),
    onSuccess: () => qc.invalidateQueries({ queryKey: keys.purchase.supplierPricesAll(supplierId) }),
  });
}

export function useRemoveAgreedRate(supplierId: string) {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: ({ itemId, version }: { itemId: string; version: number }) => api.delete("/api/v1/suppliers/{supplierId}/prices/{itemId}", { params: { supplierId, itemId }, ifMatch: version }),
    onSuccess: () => qc.invalidateQueries({ queryKey: keys.purchase.supplierPricesAll(supplierId) }),
  });
}

// ---------------------------------------------------------------- account statements (PTY-13)

export type StatementKind = "customers" | "suppliers";
export type StatementRange = { from?: string; to?: string };

/** Which channels work for this party right now, and the last sends (history only for people who may send). */
export function useStatementChannels(kind: StatementKind, id: string) {
  return useQuery({
    queryKey: keys.party.statementChannels(kind, id),
    queryFn: () => (kind === "customers" ? api.get("/api/v1/customers/{id}/statement/channels", { params: { id } }) : api.get("/api/v1/suppliers/{id}/statement/channels", { params: { id } })),
    enabled: Boolean(id),
  });
}

/** Downloads the statement PDF of the period; the browser saves it under the name the API gives. */
export function useDownloadStatement(kind: StatementKind, id: string) {
  return useMutation({
    mutationFn: async (range: StatementRange) => {
      const query = { from: range.from || undefined, to: range.to || undefined };
      const res = kind === "customers" ? await api.download("/api/v1/customers/{id}/statement", { params: { id }, query }) : await api.download("/api/v1/suppliers/{id}/statement", { params: { id }, query });
      const name = fileNameFromDisposition(res.contentDisposition, "statement.pdf");
      triggerBlobDownload(res.blob, name);
      return name;
    },
  });
}

/** Sends the statement by EMAIL or WHATSAPP; the history reloads either way (a failed attempt is recorded too). */
export function useSendStatement(kind: StatementKind, id: string) {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (body: { channel: "EMAIL" | "WHATSAPP"; from?: string; to?: string }) =>
      kind === "customers" ? api.post("/api/v1/customers/{id}/statement/send", { params: { id }, body }) : api.post("/api/v1/suppliers/{id}/statement/send", { params: { id }, body }),
    onSettled: () => qc.invalidateQueries({ queryKey: keys.party.statementChannels(kind, id) }),
  });
}
