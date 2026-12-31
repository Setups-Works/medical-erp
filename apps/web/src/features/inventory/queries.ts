"use client";

import { keepPreviousData, useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { isApiError, type BatchCategoryCreateRequest, type BatchCategoryUpdateRequest, type BatchStatusRequest, type DamagedMoveRequest, type MrpRevisionRequest, type NewAdjustmentRequest, type NewRackRequest, type RackUpdateRequest, type ReorderLevelRequest } from "@marunthagam/api-client";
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

// ---------------------------------------------------------------- stock movement history (INV-02 / RPT-04)

export const LEDGER_PAGE_SIZE = 25;

/** `from` / `to` are yyyy-MM-dd or left out (the API then picks its default period); `type` is one of the API's `types`. */
export type LedgerDirection = "IN" | "OUT";
export type LedgerFilter = { from?: string; to?: string; type?: string; direction?: LedgerDirection; q?: string };

/** One page of the movement ledger for a period (newest first) with the whole-set summary and the allowed types. */
export function useStockLedger(filter: LedgerFilter, page: number, enabled = true) {
  return useQuery({
    queryKey: keys.inventory.ledger(filter, page),
    queryFn: () => api.get("/api/v1/stock/movements", { query: { ...filter, page, size: LEDGER_PAGE_SIZE } }),
    placeholderData: keepPreviousData,
    enabled,
  });
}

// ---------------------------------------------------------------- expiry dashboard (INV-05)

export const EXPIRY_PAGE_SIZE = 25;

/** "30" / "60" / "90" (from the API's `windows`) or "EXPIRED". Nothing here knows which windows exist. */
export type ExpiryFilter = { window?: string; q?: string; branchId?: string };

/** One page of batches in a window, with a summary of every window. The first call (no window) asks for the API's default. */
export function useExpiry(filter: ExpiryFilter, page: number) {
  return useQuery({
    queryKey: keys.inventory.expiry(filter, page),
    queryFn: () => api.get("/api/v1/stock/expiry", { query: { ...filter, page, size: EXPIRY_PAGE_SIZE } }),
    placeholderData: keepPreviousData,
  });
}

// ---------------------------------------------------------------- damaged stock bucket (MKT-04)

export const DAMAGED_PAGE_SIZE = 25;

export type DamagedView = "ALL" | "UNCLAIMED";
export type DamagedFilter = { q?: string; branchId?: string; view?: DamagedView };

/** One page of batches written off as damaged, with what breakage claims already cover and totals for the whole filtered list. */
export function useDamagedStock(filter: DamagedFilter, page: number, enabled = true) {
  return useQuery({
    enabled,
    queryKey: keys.inventory.damaged(filter, page),
    queryFn: () => api.get("/api/v1/stock/damaged", { query: { ...filter, page, size: DAMAGED_PAGE_SIZE } }),
    placeholderData: keepPreviousData,
  });
}

/** Puts damaged goods back on the shelf or records that they were thrown away; both change stock, so every stock list reloads. */
export function useMoveDamagedStock(batchId: string) {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: ({ body, idempotencyKey }: { body: DamagedMoveRequest; idempotencyKey: string }) => api.post("/api/v1/stock/damaged/{batchId}/moves", { params: { batchId }, body, idempotencyKey }),
    onSettled: () => qc.invalidateQueries({ queryKey: ["inventory"] }),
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

/**
 * Batches to pick from (search 2+ letters). No previous-page placeholder: a pick must never be made from the last search's list.
 * `expiredOnly` asks the server for batches past their expiry date that still have stock (its date, not the browser's).
 */
export function usePickBatches(q: string | undefined, branchId: string | undefined, page: number, enabled = true, expiredOnly = false) {
  return useQuery({
    queryKey: [...keys.inventory.pickBatches(q ?? "", branchId ?? ""), page, expiredOnly],
    queryFn: () => api.get("/api/v1/stock/batches/pick", { query: { q, branchId, expiredOnly: expiredOnly || undefined, page, size: PICK_BATCH_PAGE_SIZE } }),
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

/** The most medicines one save can put on a rack (RackController). */
export const RACK_ITEMS_MAX = 200;

export const useRackItems = (id: string, page: number) =>
  useQuery({ queryKey: keys.inventory.rackItems(id, page), queryFn: () => api.get("/api/v1/racks/{id}/items", { params: { id }, query: { page, size: RACK_PAGE_SIZE } }), placeholderData: keepPreviousData, enabled: Boolean(id) });

export const useActiveRacks = (enabled: boolean) =>
  useQuery({ queryKey: keys.inventory.activeRacks, queryFn: () => api.get("/api/v1/racks", { query: { active: true, page: 0, size: 200 } }), enabled });

export const useItemRacks = (itemId: string, enabled: boolean) =>
  useQuery({ queryKey: keys.inventory.itemRacks(itemId), queryFn: () => api.get("/api/v1/racks/of-item/{itemId}", { params: { itemId } }), enabled: enabled && Boolean(itemId), retry: false });

export function usePlaceItems() {
  const done = useRackReload();
  return useMutation({ mutationFn: ({ id, itemIds }: { id: string; itemIds: string[] }) => api.post("/api/v1/racks/{id}/items", { params: { id }, body: { itemIds } }), onSuccess: done });
}

export function useTakeOffRack() {
  const done = useRackReload();
  return useMutation({ mutationFn: ({ id, itemId }: { id: string; itemId: string }) => api.delete("/api/v1/racks/{id}/items/{itemId}", { params: { id, itemId } }), onSuccess: done });
}

// ---------------------------------------------------------------- batch categories (IJX-03)

export const BATCH_CATEGORY_PAGE_SIZE = 50;
export type BatchCategoryFilter = { q?: string; active?: boolean };

/** One page of batch categories; `counts` (active / inactive matching the search) feed the tab labels. */
export function useBatchCategories(filter: BatchCategoryFilter, page: number, enabled: boolean) {
  return useQuery({
    queryKey: keys.inventory.batchCategories(filter, page),
    queryFn: () => api.get("/api/v1/batch-categories", { query: { ...filter, page, size: BATCH_CATEGORY_PAGE_SIZE } }),
    placeholderData: keepPreviousData,
    enabled,
  });
}

function useBatchCategoryReload() {
  const qc = useQueryClient();
  return () => qc.invalidateQueries({ queryKey: ["inventory", "batch-categories"] });
}

/** `idempotencyKey`: one per open form, so a retried submit never adds the category twice. */
export function useCreateBatchCategory() {
  const done = useBatchCategoryReload();
  return useMutation({
    mutationFn: ({ body, idempotencyKey }: { body: BatchCategoryCreateRequest; idempotencyKey: string }) => api.post("/api/v1/batch-categories", { body, idempotencyKey }),
    onSuccess: done,
  });
}

/** Changes the name or description, or switches it off or on (the whole set of values, If-Match = its version). */
export function useUpdateBatchCategory() {
  const done = useBatchCategoryReload();
  return useMutation({
    mutationFn: ({ id, body, version }: { id: string; body: BatchCategoryUpdateRequest; version: number }) => api.put("/api/v1/batch-categories/{id}", { params: { id }, body, ifMatch: version }),
    onSuccess: done,
    // Someone else changed it first: reload so the list shows what they did.
    onError: (e) => (isApiError(e) && e.code === "COMMON_VERSION_CONFLICT" ? done() : undefined),
  });
}

/** Stock grouped by batch category (needs inventory.stock.view); `branchId` limits it to one branch. */
export function useStockByCategory(branchId: string | undefined, enabled: boolean) {
  return useQuery({
    queryKey: keys.inventory.stockByCategory(branchId),
    queryFn: () => api.get("/api/v1/stock/by-category", { query: { branchId } }),
    placeholderData: keepPreviousData,
    enabled,
  });
}

// ---------------------------------------------------------------- low stock and reorder levels (INV-06)

export const LOW_STOCK_PAGE_SIZE = 25;
export const LEVEL_PAGE_SIZE = 25;

/** What the Low stock list can show, as the API takes it: low and out, out only, or every medicine with a level. */
export type LowStockView = "LOW" | "OUT" | "ALL";
export type LowStockFilter = { q?: string; view?: LowStockView; branchId?: string };
export type LevelFilter = { q?: string; branchId?: string };

/** One page of reorder candidates with the summary of every level (Low, Out, Levels set). */
export function useLowStock(filter: LowStockFilter, page: number) {
  return useQuery({
    queryKey: keys.inventory.lowStock(filter, page),
    queryFn: () => api.get("/api/v1/stock/low-stock", { query: { ...filter, page, size: LOW_STOCK_PAGE_SIZE } }),
    placeholderData: keepPreviousData,
  });
}

/** The reorder levels that are set. `enabled` keeps the second tab from loading until it is opened. */
export function useReorderLevels(filter: LevelFilter, page: number, enabled = true) {
  return useQuery({
    queryKey: keys.inventory.reorderLevels(filter, page),
    queryFn: () => api.get("/api/v1/stock/reorder-levels", { query: { ...filter, page, size: LEVEL_PAGE_SIZE } }),
    placeholderData: keepPreviousData,
    enabled,
  });
}

/** A level changes both lists, the summary and the dashboard's Low stock tile, so everything under inventory reloads. */
function useLevelReload() {
  const qc = useQueryClient();
  return () => qc.invalidateQueries({ queryKey: ["inventory"] });
}

/** Create (no `version`: the API answers 201) or change (`version` = If-Match: 200). The whole level is sent every time. */
export function useSaveReorderLevel() {
  const done = useLevelReload();
  return useMutation({
    mutationFn: ({ itemId, body, version }: { itemId: string; body: ReorderLevelRequest; version?: number }) =>
      api.put("/api/v1/stock/reorder-levels/{itemId}", { params: { itemId }, body, ifMatch: version }),
    onSuccess: done,
    // After a 409 the lists reload too, so the next try carries the current version.
    onError: done,
  });
}

export function useRemoveReorderLevel() {
  const done = useLevelReload();
  return useMutation({
    mutationFn: ({ itemId, branchId, version }: { itemId: string; branchId: string; version: number }) =>
      api.delete("/api/v1/stock/reorder-levels/{itemId}", { params: { itemId }, query: { branchId }, ifMatch: version }),
    onSuccess: done,
    onError: done,
  });
}

// ---------------------------------------------------------------- stock valuation (INV-10)

export const VALUATION_PAGE_SIZE = 25;

/** "BRANCH" or "MEDICINE", as the API takes it. */
export type ValuationGroupBy = "BRANCH" | "MEDICINE";
export type ValuationFilter = { asOn?: string; groupBy: ValuationGroupBy; q?: string };

/** One page of value groups as on a date, with totals for the whole filter. */
export function useValuation(filter: ValuationFilter, page: number, enabled = true) {
  return useQuery({
    queryKey: keys.inventory.valuation(filter, page),
    queryFn: () => api.get("/api/v1/stock/valuation", { query: { ...filter, page, size: VALUATION_PAGE_SIZE } }),
    placeholderData: keepPreviousData,
    enabled,
  });
}

// ---------------------------------------------------------------- stock reconciliation (INV-12)

export const DRIFT_PAGE_SIZE = 25;
export const RUN_PAGE_SIZE = 10;

export type DriftView = "DRIFT" | "ALL";

/** One page of batches whose balance differs from the ledger (or every batch checked), with the summary and last run. */
export function useReconciliation(view: DriftView, page: number) {
  return useQuery({
    queryKey: keys.inventory.reconciliation({ view }, page),
    queryFn: () => api.get("/api/v1/stock/reconciliation", { query: { view, page, size: DRIFT_PAGE_SIZE } }),
    placeholderData: keepPreviousData,
  });
}

/** The recent checks, newest first. */
export const useReconciliationRuns = () =>
  useQuery({ queryKey: keys.inventory.reconciliationRuns(0), queryFn: () => api.get("/api/v1/stock/reconciliation/runs", { query: { page: 0, size: RUN_PAGE_SIZE } }) });

/** Runs the check now. It changes no stock and takes no Idempotency-Key; the list, the summary and the runs reload. */
export function useRunReconciliation() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: () => api.post("/api/v1/stock/reconciliation/runs"),
    onSuccess: () => qc.invalidateQueries({ queryKey: ["inventory", "reconciliation"] }),
  });
}

// ---------------------------------------------------------------- one batch (/inventory/batches/[id]; INV-01, INV-02, INV-20)

export const useBatch = (id: string) =>
  useQuery({
    queryKey: keys.inventory.batch(id),
    queryFn: () => api.get("/api/v1/stock/batches/{id}", { params: { id } }),
    enabled: Boolean(id),
  });

/** One page of this batch's stock movements, newest first. */
export const useBatchLedger = (id: string, page: number) =>
  useQuery({
    queryKey: keys.inventory.batchLedger(id, page),
    queryFn: () => api.get("/api/v1/stock/batches/{id}/movements", { params: { id }, query: { page, size: MOVEMENT_PAGE_SIZE } }),
    enabled: Boolean(id),
    placeholderData: keepPreviousData,
  });

/** Block, recall or release. Never optimistic; every stock list reloads, also after a 409 so the next try is current. */
export function useChangeBatchStatus(id: string) {
  const qc = useQueryClient();
  const reload = () => qc.invalidateQueries({ queryKey: ["inventory"] });
  return useMutation({
    mutationFn: ({ body, version }: { body: BatchStatusRequest; version: number }) =>
      api.post("/api/v1/stock/batches/{id}/status", { params: { id }, body, ifMatch: version }),
    onSuccess: reload,
    onError: reload,
  });
}

/** Gives this batch a category, or takes it off (no categoryId). Never optimistic; every stock list and the report reload. */
export function useChangeBatchCategory(id: string) {
  const qc = useQueryClient();
  const reload = () => qc.invalidateQueries({ queryKey: ["inventory"] });
  return useMutation({
    mutationFn: ({ categoryId, version }: { categoryId: string | undefined; version: number }) =>
      api.put("/api/v1/stock/batches/{id}/category", { params: { id }, body: categoryId ? { categoryId } : {}, ifMatch: version }),
    onSuccess: reload,
    onError: reload,
  });
}

// ---------------------------------------------------------------- batch recalls (/inventory/recalls; INV-20)

export const RECALL_PAGE_SIZE = 25;
export type RecallFilter = { q?: string; status?: "BLOCKED" | "RECALLED"; branchId?: string };

/** One page of blocked and recalled batches, recalled first, with totals for the whole filter. */
export const useRecalls = (filter: RecallFilter, page: number) =>
  useQuery({
    queryKey: keys.inventory.recalls(filter, page),
    queryFn: () => api.get("/api/v1/stock/batches/recalls", { query: { ...filter, page, size: RECALL_PAGE_SIZE } }),
    placeholderData: keepPreviousData,
  });

// ---------------------------------------------------------------- dead and slow-moving stock (INV-13)

export const NON_MOVING_PAGE_SIZE = 25;
export type NonMovingFilter = { q?: string; branchId?: string; class?: string; deadDays?: string; coverDays?: string };

/** One page of stock that is not selling, with the count and value of each class over the other filters. */
export function useNonMoving(filter: NonMovingFilter, page: number) {
  return useQuery({
    queryKey: keys.inventory.nonMoving(filter, page),
    queryFn: () => api.get("/api/v1/stock/non-moving", { query: { ...filter, deadDays: filter.deadDays ? Number(filter.deadDays) : undefined, coverDays: filter.coverDays ? Number(filter.coverDays) : undefined, page, size: NON_MOVING_PAGE_SIZE } }),
    placeholderData: keepPreviousData,
  });
}

// ---------------------------------------------------------------- fast-moving stock, ABC ranking and stock flow (ANX-02)

export const FAST_MOVING_PAGE_SIZE = 25;
export type FastMovingFilter = { q?: string; branchId?: string; class?: string; by?: string; from?: string; to?: string };

/** One page of the ABC ranking with the class totals and the stock-flow card. `enabled` holds the request back while the period is invalid. */
export function useFastMoving(filter: FastMovingFilter, page: number, enabled = true) {
  return useQuery({
    queryKey: keys.inventory.fastMoving(filter, page),
    queryFn: () => api.get("/api/v1/stock/fast-moving", { query: { ...filter, page, size: FAST_MOVING_PAGE_SIZE } }),
    enabled,
    placeholderData: keepPreviousData,
  });
}

// ---------------------------------------------------------------- stock aging (INV-16)

export const AGING_PAGE_SIZE = 25;
export type AgingFilter = { q?: string; branchId?: string; basis?: string };

/** One page of medicines with their stock per age bucket, and the total of every bucket. */
export function useAging(filter: AgingFilter, page: number) {
  return useQuery({
    queryKey: keys.inventory.aging(filter, page),
    queryFn: () => api.get("/api/v1/stock/aging", { query: { ...filter, page, size: AGING_PAGE_SIZE } }),
    placeholderData: keepPreviousData,
  });
}

// ---------------------------------------------------------------- MRP revision (INV-19)

/** The MRP changes of a medicine, latest first. Needs inventory.stock.view. */
export const useMrpRevisions = (itemId: string) =>
  useQuery({ queryKey: ["inventory", "mrp-revisions", itemId], queryFn: () => api.get("/api/v1/mrp-revisions", { query: { itemId } }), enabled: itemId !== "" });

/** Every MRP the batches of a medicine have had, latest first. Needs inventory.stock.view. */
export const useItemPriceHistory = (itemId: string, enabled: boolean) =>
  useQuery({ queryKey: ["inventory", "price-history", itemId], queryFn: () => api.get("/api/v1/mrp-revisions/price-history", { query: { itemId } }), enabled: enabled && itemId !== "" });

/** Changes an MRP now or from a day, or cancels one that is still waiting. Never optimistic; stock screens reload. */
export function useMrpRevisionActions() {
  const qc = useQueryClient();
  const onSettled = () => qc.invalidateQueries({ queryKey: ["inventory"] });
  return {
    create: useMutation({ mutationFn: (body: MrpRevisionRequest) => api.post("/api/v1/mrp-revisions", { body }), onSettled }),
    cancel: useMutation({ mutationFn: (id: string) => api.post("/api/v1/mrp-revisions/{id}/cancel", { params: { id } }), onSettled }),
  };
}
