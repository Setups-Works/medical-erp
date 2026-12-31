"use client";

import { keepPreviousData, useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import type { HsnRateEndDateRequest, NewHsnRateRequest, NewTaxRateRequest, RateChangeRequest, TaxRateEndDateRequest } from "@marunthagam/api-client";
import { api } from "@/lib/api";
import { keys } from "@/lib/query/keys";

// GST configuration (GST-09). Every call needs taxation.settings.manage; the API checks each one.

export const RATE_PAGE_SIZE = 50;
export const HSN_PAGE_SIZE = 50;
/** The most the API returns in one page: enough for the rate pickers, which need every rate the business has. */
const CHOICES_SIZE = 200;

export type RateFilter = { active?: boolean };
export type HsnFilter = { q?: string; taxRateId?: string; active?: boolean };

export const useGstRegistrations = () => useQuery({ queryKey: keys.gst.registrations, queryFn: () => api.get("/api/v1/gst/registrations") });

export function useTaxRates(filter: RateFilter, page: number) {
  return useQuery({
    queryKey: keys.gst.taxRateList(filter, page),
    queryFn: () => api.get("/api/v1/tax-rates", { query: { ...filter, page, size: RATE_PAGE_SIZE } }),
    placeholderData: keepPreviousData,
  });
}

/** Every tax rate, for the HSN form and filter pickers. */
export const taxRateChoicesQuery = () => ({ queryKey: keys.gst.taxRateChoices, queryFn: () => api.get("/api/v1/tax-rates", { query: { page: 0, size: CHOICES_SIZE } }) });
export const useTaxRateChoices = () => useQuery(taxRateChoicesQuery());

/** Suggested pharmacy rates for the add form; reference data, so it is not refetched while the screen is open. */
export const useTaxRatePresets = () => useQuery({ queryKey: keys.gst.taxRatePresets, queryFn: () => api.get("/api/v1/tax-rates/presets"), staleTime: Infinity });

export function useHsnRates(filter: HsnFilter, page: number) {
  return useQuery({
    queryKey: keys.gst.hsnRateList(filter, page),
    queryFn: () => api.get("/api/v1/hsn-rates", { query: { ...filter, page, size: HSN_PAGE_SIZE } }),
    placeholderData: keepPreviousData,
  });
}

/** A rate change can move the "in use" counts and the rate shown on HSN rows, so both lists are refetched. */
function useGstInvalidation() {
  const qc = useQueryClient();
  return () => Promise.all([qc.invalidateQueries({ queryKey: keys.gst.taxRates }), qc.invalidateQueries({ queryKey: keys.gst.hsnRates }), qc.invalidateQueries({ queryKey: keys.catalog.all })]);
}

export function useCreateTaxRate() {
  const done = useGstInvalidation();
  return useMutation({ mutationFn: (body: NewTaxRateRequest) => api.post("/api/v1/tax-rates", { body }), onSuccess: done });
}

export function useEndTaxRate() {
  const done = useGstInvalidation();
  return useMutation({
    mutationFn: ({ id, body, version }: { id: string; body: TaxRateEndDateRequest; version: number }) => api.put("/api/v1/tax-rates/{id}", { params: { id }, body, ifMatch: version }),
    onSuccess: done,
  });
}

/** Marunthagam's suggested GST for an HSN, with the business's own rate for it. Asked only when the person presses Fetch. */
export const hsnGstLookupQuery = (hsn: string) => ({ queryKey: [...keys.gst.hsnRates, "lookup", hsn], queryFn: () => api.get("/api/v1/hsn-rates/lookup", { query: { hsn } }) });

export function useCreateHsnRate() {
  const done = useGstInvalidation();
  return useMutation({ mutationFn: (body: NewHsnRateRequest) => api.post("/api/v1/hsn-rates", { body }), onSuccess: done });
}

export function useEndHsnRate() {
  const done = useGstInvalidation();
  return useMutation({
    mutationFn: ({ id, body, version }: { id: string; body: HsnRateEndDateRequest; version: number }) => api.put("/api/v1/hsn-rates/{id}", { params: { id }, body, ifMatch: version }),
    onSuccess: done,
  });
}

// ---------------------------------------------------------------- GST rate changes (GST-15)

export const RATE_CHANGE_PAGE_SIZE = 25;
export type RateChangeFilter = { hsn?: string };

export function useRateChanges(filter: RateChangeFilter, page: number) {
  return useQuery({
    queryKey: keys.gst.rateChangeList(filter, page),
    queryFn: () => api.get("/api/v1/gst/rate-changes", { query: { ...filter, page, size: RATE_CHANGE_PAGE_SIZE } }),
    placeholderData: keepPreviousData,
  });
}

/** One saved change with its report; nothing is fetched until a row is opened. */
export const useRateChange = (id: string | null) =>
  useQuery({ queryKey: keys.gst.rateChange(id ?? ""), queryFn: () => api.get("/api/v1/gst/rate-changes/{id}", { params: { id: id ?? "" } }), enabled: Boolean(id) });

/** The preview saves nothing, so it is a mutation the drawer calls on demand rather than a cached query. */
export const usePreviewRateChange = () => useMutation({ mutationFn: (body: RateChangeRequest) => api.post("/api/v1/gst/rate-changes/preview", { body }) });

/** Applying adds and ends HSN rates, so the GST settings lists are refetched too. */
export function useApplyRateChange() {
  const qc = useQueryClient();
  const done = useGstInvalidation();
  return useMutation({
    mutationFn: (body: RateChangeRequest) => api.post("/api/v1/gst/rate-changes", { body }),
    onSuccess: () => Promise.all([qc.invalidateQueries({ queryKey: keys.gst.rateChanges }), done()]),
  });
}

// ---------------------------------------------------------------- invoice validation (/gst/validation, GST-11)

export const VALIDATION_PAGE_SIZE = 25;

/** Filters as the API takes them; status / outcome undefined = drafts and posted / every outcome. */
export type ValidationFilter = { from: string; to: string; status?: "DRAFT" | "POSTED" | "REVERSED"; outcome?: "ERRORS" | "WARNINGS" | "CLEAN" };

/** One page of checked purchase invoices, problems first, with the summary of the whole range. */
export function useInvoiceChecks(filter: ValidationFilter, page: number, enabled: boolean) {
  return useQuery({
    queryKey: keys.gstValidation.invoices(filter, page),
    queryFn: () => api.get("/api/v1/gst/validation/invoices", { query: { ...filter, page, size: VALIDATION_PAGE_SIZE } }),
    enabled,
    placeholderData: keepPreviousData,
  });
}

/** One invoice's check with its lines and the rate the HSN masters give each. */
export function useInvoiceCheck(id: string | null) {
  return useQuery({
    queryKey: keys.gstValidation.invoice(id ?? ""),
    queryFn: () => api.get("/api/v1/gst/validation/invoices/{id}", { params: { id: id ?? "" } }),
    enabled: Boolean(id),
  });
}

/** Medicines without HSN, HSN codes without a rate today and parties whose GSTIN is wrong. */
export function useMastersCheck(enabled: boolean) {
  return useQuery({ queryKey: keys.gstValidation.masters, queryFn: () => api.get("/api/v1/gst/validation/masters"), enabled });
}

// HSN summary (GST-02, /gst/hsn-summary). Needs taxation.report.view; the API checks each call. Read-only.

export type HsnSummaryFilter = { from: string; to: string; companyId?: string; branchId?: string };

/** Companies and branches for the filters, and the longest period (days) one report covers. */
export const useHsnSummaryOptions = () => useQuery({ queryKey: keys.hsnSummary.options, queryFn: () => api.get("/api/v1/gst/hsn-summary/options") });

/** The summary of posted sales invoices for the applied filters (not paged: the window is capped). */
export function useHsnSummary(filter: HsnSummaryFilter, enabled: boolean) {
  return useQuery({
    queryKey: keys.hsnSummary.report(filter),
    queryFn: () => api.get("/api/v1/gst/hsn-summary", { query: filter }),
    enabled,
    placeholderData: keepPreviousData,
  });
}
