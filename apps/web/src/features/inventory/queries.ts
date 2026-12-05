"use client";

import { keepPreviousData, useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import type { NewAdjustmentRequest, NewRackRequest, RackUpdateRequest } from "@meno/api-client";
import { api } from "@/lib/api";
import { keys } from "@/lib/query/keys";

/** The six headline tiles of the Inventory dashboard (DSH-04). Needs inventory.dashboard.view; the API checks it. */
export const useInventoryDashboard = () =>
  useQuery({ queryKey: keys.inventory.dashboard, queryFn: () => api.get("/api/v1/dashboard/inventory") });

// ---------------------------------------------------------------- stock overview (inventory /api/v1/stock, RPT-04 / INV-10)

export const STOCK_PAGE_SIZE = 25;
export const MOVEMENT_PAGE_SIZE = 25;

/** What the stock list can show, as the API takes it. */
export type StockView = "ALL" | "IN_STOCK" | "NEAR_EXPIRY" | "EXPIRED";
export type StockFilter = { q?: string; view?: StockView; branchId?: string };

/** One page of medicines with stock on hand, totals for the whole filter. The previous page stays while the next loads. */
export function useStock(filter: StockFilter, page: number) {
  return useQuery({
    queryKey: keys.inventory.stock(filter, page),
    queryFn: () => api.get("/api/v1/stock", { query: { ...filter, page, size: STOCK_PAGE_SIZE } }),
    placeholderData: keepPreviousData,
  });
}

/** The batches of one medicine (empty ones included, so a sold-out batch is still visible). Loads only while its drawer is open. */
export const useStockBatches = (itemId: string) =>
  useQuery({
    queryKey: keys.inventory.batches(itemId),
    queryFn: () => api.get("/api/v1/stock/items/{itemId}/batches", { params: { itemId }, query: { includeEmpty: true } }),
    enabled: Boolean(itemId),
  });

/** One page of a medicine's stock movements, newest first. */
export const useStockMovements = (itemId: string, page: number, enabled: boolean) =>
  useQuery({
    queryKey: keys.inventory.movements(itemId, page),
    queryFn: () => api.get("/api/v1/stock/items/{itemId}/movements", { params: { itemId }, query: { page, size: MOVEMENT_PAGE_SIZE } }),
    enabled: Boolean(itemId) && enabled,
    placeholderData: keepPreviousData,
  });

// ---------------------------------------------------------------- batch stock (inventory /api/v1/stock/batches, INV-01)

export const BATCH_STOCK_PAGE_SIZE = 25;

/** A batch's status as the API takes it (the closed list of DATA_MODEL.md). */
export type BatchStatus = "ACTIVE" | "BLOCKED" | "RECALLED";
export type BatchStockFilter = { q?: string; view?: StockView; branchId?: string; status?: BatchStatus };

/** One page of batches over all medicines, earliest expiry first, with totals for the whole filter. */
export function useBatchStock(filter: BatchStockFilter, page: number) {
  return useQuery({
    queryKey: keys.inventory.batchStock(filter, page),
    queryFn: () => api.get("/api/v1/stock/batches", { query: { ...filter, page, size: BATCH_STOCK_PAGE_SIZE } }),
    placeholderData: keepPreviousData,
  });
}


// ---------------------------------------------------------------- expiry dashboard (INV-05)

export const EXPIRY_PAGE_SIZE = 25;

/** "30" / "60" / "90" (from the API's `windows`) or "EXPIRED". Nothing here knows which windows exist. */
export type ExpiryFilter = { window?: string; q?: string };

/** One page of batches in a window, with a summary of every window. The first call (no window) asks for the API's default. */
export function useExpiry(filter: ExpiryFilter, page: number) {
  return useQuery({
    queryKey: keys.inventory.expiry(filter, page),
    queryFn: () => api.get("/api/v1/stock/expiry", { query: { ...filter, page, size: EXPIRY_PAGE_SIZE } }),
    placeholderData: keepPreviousData,
  });
}

/** The tenant's branches for the branch filter (needs inventory.stock.view, like the stock itself). */
export const useStockBranches = () =>
  useQuery({ queryKey: keys.inventory.branches, queryFn: () => api.get("/api/v1/stock/branches"), staleTime: 5 * 60_000 });

// ---------------------------------------------------------------- stock adjustments (INV-07)

export const ADJUSTMENT_PAGE_SIZE = 25;
export const PICK_BATCH_PAGE_SIZE = 10;

export type AdjustmentStatusFilter = "PENDING_APPROVAL" | "APPROVED" | "REJECTED" | "CANCELLED";
export type AdjustmentFilter = { status?: AdjustmentStatusFilter; q?: string };

/** The reasons (and their direction hints) come from the API; never hard-coded. */
export const useAdjustmentReasons = () =>
  useQuery({ queryKey: keys.inventory.adjustmentReasons, queryFn: () => api.get("/api/v1/stock-adjustment-reasons"), staleTime: 5 * 60_000 });

export function useAdjustments(filter: AdjustmentFilter, page: number) {
  return useQuery({
    queryKey: keys.inventory.adjustmentList(filter, page),
    queryFn: () => api.get("/api/v1/stock-adjustments", { query: { ...filter, page, size: ADJUSTMENT_PAGE_SIZE } }),
    placeholderData: keepPreviousData,
  });
}

/** One adjustment with its lines; loads only while its drawer is open. */
export const useAdjustment = (id: string) =>
  useQuery({ queryKey: keys.inventory.adjustment(id), queryFn: () => api.get("/api/v1/stock-adjustments/{id}", { params: { id } }), enabled: Boolean(id) });

/** Batches to pick from (search 2+ letters). No previous-page placeholder: a pick must never be made from the last search's list. */
export function usePickBatches(q: string | undefined, branchId: string | undefined, page: number, enabled = true) {
  return useQuery({
    queryKey: [...keys.inventory.pickBatches(q ?? "", branchId ?? ""), page],
    queryFn: () => api.get("/api/v1/stock/batches/pick", { query: { q, branchId, page, size: PICK_BATCH_PAGE_SIZE } }),
    enabled,
  });
}

/** Stock, the dashboard and the lists all change when an adjustment is decided, so everything in inventory reloads. */
function useInventoryReload() {
  const qc = useQueryClient();
  return () => qc.invalidateQueries({ queryKey: ["inventory"] });
}

/** Never optimistic: it waits for approval. The key is made once per open form, so a retry returns the same document. */
export function useCreateAdjustment() {
  const done = useInventoryReload();
  return useMutation({
    mutationFn: ({ body, idempotencyKey }: { body: NewAdjustmentRequest; idempotencyKey: string }) => api.post("/api/v1/stock-adjustments", { body, idempotencyKey }),
    onSuccess: done,
  });
}

type Decision = { id: string; version: number };

export function useApproveAdjustment() {
  const done = useInventoryReload();
  return useMutation({
    mutationFn: ({ id, version, decisionNote }: Decision & { decisionNote?: string }) =>
      api.post("/api/v1/stock-adjustments/{id}/approve", { params: { id }, body: decisionNote ? { decisionNote } : {}, ifMatch: version }),
    onSuccess: done,
  });
}

export function useRejectAdjustment() {
  const done = useInventoryReload();
  return useMutation({
    mutationFn: ({ id, version, decisionNote }: Decision & { decisionNote: string }) =>
      api.post("/api/v1/stock-adjustments/{id}/reject", { params: { id }, body: { decisionNote }, ifMatch: version }),
    onSuccess: done,
  });
}

export function useCancelAdjustment() {
  const done = useInventoryReload();
  return useMutation({
    mutationFn: ({ id, version }: Decision) => api.post("/api/v1/stock-adjustments/{id}/cancel", { params: { id }, ifMatch: version }),
    onSuccess: done,
  });
}

// ---------------------------------------------------------------- racks (CAT-07)

export const RACK_PAGE_SIZE = 50;
export type RackFilter = { q?: string; active?: boolean; branchId?: string };

export function useRacks(filter: RackFilter, page: number) {
  return useQuery({
    queryKey: keys.inventory.racks(filter, page),
    queryFn: () => api.get("/api/v1/racks", { query: { ...filter, page, size: RACK_PAGE_SIZE } }),
    placeholderData: keepPreviousData,
  });
}

/**
 * The branches a rack can be added to. There is no branch list that needs only the rack permissions, so this uses the
 * team options (identity.invitation.view). It may be refused for a person without that permission: the screen then
 * offers only the branches that already have racks. Same key and call as the Users screen, so one fetch serves both.
 */
export const useRackBranches = () =>
  useQuery({ queryKey: keys.team.options, queryFn: () => api.get("/api/v1/team/options"), staleTime: 5 * 60_000, retry: false });

function useRackReload() {
  const qc = useQueryClient();
  return () => qc.invalidateQueries({ queryKey: ["inventory", "racks"] });
}

export function useCreateRack() {
  const done = useRackReload();
  return useMutation({ mutationFn: (body: NewRackRequest) => api.post("/api/v1/racks", { body }), onSuccess: done });
}

export function useUpdateRack() {
  const done = useRackReload();
  return useMutation({
    mutationFn: ({ id, body, version }: { id: string; body: RackUpdateRequest; version: number }) => api.put("/api/v1/racks/{id}", { params: { id }, body, ifMatch: version }),
    onSuccess: done,
  });
}
