"use client";

import { useQuery } from "@tanstack/react-query";
import { api } from "@/lib/api";
import { keys } from "@/lib/query/keys";

// Barcode label printing (INV-15). Printing reads data and writes nothing, so there are only queries here.

/** Sizes, fields and the most labels in one job: configuration on the server (needs catalog.barcode.print). */
export const useLabelOptions = () => useQuery({ queryKey: keys.catalog.labelOptions, queryFn: () => api.get("/api/v1/barcodes/label-options"), staleTime: 300_000 });

/** A medicine's barcodes, to pick the one to print. The barcode lists reload it after a new own-label barcode is made. */
export const useItemBarcodes = (itemId: string) =>
  useQuery({ queryKey: keys.catalog.itemBarcodes(itemId), queryFn: () => api.get("/api/v1/items/{id}/barcodes", { params: { id: itemId } }), enabled: Boolean(itemId) });

/** The medicine's batches that still have stock, for the batch no, expiry and MRP on the label (needs inventory.stock.view). */
export const useLabelBatches = (itemId: string, enabled: boolean) =>
  useQuery({
    queryKey: keys.catalog.labelBatches(itemId),
    queryFn: () => api.get("/api/v1/stock/items/{itemId}/batches", { params: { itemId }, query: { includeEmpty: false } }),
    enabled: Boolean(itemId) && enabled,
  });
