"use client";

import { keepPreviousData, useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import type { ItemCreateRequest } from "@marunthagam/api-client";
import { api } from "@/lib/api";
import { keys } from "@/lib/query/keys";

// ---------------------------------------------------------------- Add medicine (CAT-01, CAT-02, CAT-14, CAT-25)

/** Everything the Add medicine form picks from: departments, categories, units, GST rates in force… (rule 13). */
export const useAddOptions = () => useQuery({ queryKey: keys.catalog.addOptions, queryFn: () => api.get("/api/v1/items/add-options"), staleTime: 60_000 });

/** The HSN codes the medicine form offers, with their GST today. */
export const useHsnCodes = () => useQuery({ queryKey: keys.catalog.hsnCodes, queryFn: () => api.get("/api/v1/items/hsn-codes"), staleTime: 60_000 });

/** The GST an HSN carries today (shown, never typed). Only asked for a complete 4, 6 or 8 digit HSN. */
export const useHsnTax = (hsn: string) =>
  useQuery({ queryKey: keys.catalog.hsnTax(hsn), queryFn: () => api.get("/api/v1/items/hsn-tax", { query: { hsn } }), enabled: /^[0-9]{4}([0-9]{2}){0,2}$/.test(hsn) });

/** Adds the medicine with its barcodes in one request; the lists reload afterwards. */
export function useCreateItem() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (body: ItemCreateRequest) => api.post("/api/v1/items", { body }),
    onSuccess: () => {
      void qc.invalidateQueries({ queryKey: keys.catalog.all, predicate: (q) => q.queryKey[1] !== "detail" });
    },
  });
}

/** A medicine's department, units, GST in force and barcodes. */
export const useItemProfile = (id: string) =>
  useQuery({ queryKey: keys.catalog.profile(id), queryFn: () => api.get("/api/v1/items/{id}/profile", { params: { id } }), enabled: Boolean(id) });

// ---------------------------------------------------------------- barcodes (CAT-04)

export const BARCODE_PAGE_SIZE = 25;

export const useBarcodeKinds = () => useQuery({ queryKey: keys.catalog.barcodeKinds, queryFn: () => api.get("/api/v1/barcodes/kinds"), staleTime: 300_000 });

export function useBarcodes(filter: { q?: string; kind?: string }, page: number) {
  return useQuery({
    queryKey: keys.catalog.barcodes(filter, page),
    queryFn: () => api.get("/api/v1/barcodes", { query: { ...filter, page, size: BARCODE_PAGE_SIZE } }),
    placeholderData: keepPreviousData,
  });
}

/** What a typed or scanned code finds; 404 is "no medicine has it" (not an error to show in red). */
export function useLookupBarcode() {
  return useMutation({ mutationFn: (code: string) => api.get("/api/v1/barcodes/lookup", { query: { code } }) });
}

function useBarcodeInvalidation() {
  const qc = useQueryClient();
  return () => void qc.invalidateQueries({ queryKey: keys.catalog.all, predicate: (q) => q.queryKey[1] !== "detail" });
}

export function useAddBarcode() {
  const done = useBarcodeInvalidation();
  return useMutation({ mutationFn: ({ itemId, code }: { itemId: string; code: string }) => api.post("/api/v1/items/{id}/barcodes", { params: { id: itemId }, body: { code } }), onSuccess: done });
}

export function useGenerateBarcode() {
  const done = useBarcodeInvalidation();
  return useMutation({ mutationFn: (itemId: string) => api.post("/api/v1/items/{id}/barcodes/generate", { params: { id: itemId } }), onSuccess: done });
}

export function useRemoveBarcode() {
  const done = useBarcodeInvalidation();
  return useMutation({
    mutationFn: ({ itemId, barcodeId }: { itemId: string; barcodeId: string }) => api.delete("/api/v1/items/{id}/barcodes/{barcodeId}", { params: { id: itemId, barcodeId } }),
    onSuccess: done,
  });
}

// ---------------------------------------------------------------- medicine reference (CAT-24, INT-12)

/** Shortest search the reference accepts (the API checks it too). */
export const REFERENCE_MIN = 2;

/**
 * Matches in the Indian medicine reference for what was typed (already debounced by the caller). Never cached: each
 * new text cancels the request before it through the query's abort signal. marunthagam-api is the only caller of the
 * provider; a 503 means "enter it by hand" and is not retried.
 */
export const useMedicineReferenceSearch = (q: string) =>
  useQuery({
    queryKey: keys.catalog.reference(q),
    queryFn: ({ signal }) => api.get("/api/v1/medicine-reference/search", { query: { q, limit: 8 }, signal }),
    enabled: q.length >= REFERENCE_MIN,
    retry: false,
    staleTime: 0,
    gcTime: 0,
  });

/** One medicine from the reference (pack type and size come only with the full product). */
export function useMedicineReferenceProduct() {
  return useMutation({ mutationFn: (productId: string) => api.get("/api/v1/medicine-reference/products/{productId}", { params: { productId } }) });
}
