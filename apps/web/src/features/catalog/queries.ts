"use client";

import { keepPreviousData, useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import type { DiscontinueRequest, NewUnitConversionRequest, NewUnitRequest, UnitUpdateRequest, ScheduleRuleRequest, BrandUpdateRequest, ManufacturerRequest, CategoryUpdateRequest, NewBrandRequest, NewCompositionRequest, NewSaltRequest, SaltUpdateRequest, ItemUpdateRequest, NewCategoryRequest, Paths, StorageConditionRequest } from "@marunthagam/api-client";
import type { ItemMergeForm } from "@marunthagam/validation";
import { api } from "@/lib/api";
import { isVersionConflict } from "./discontinued";
import { keys } from "@/lib/query/keys";
import { usePickList } from "@/hooks/usePickList";

// ---------------------------------------------------------------- medicine list (catalog /api/v1/items)

/** Filters as the API takes them (generated from the spec); undefined means "any". */
export type ItemFilter = Omit<NonNullable<Paths["/api/v1/items"]["get"]["parameters"]["query"]>, "page" | "size">;

export const ITEM_PAGE_SIZE = 50;

/** Manufacturers and dosage forms in use, and the schedule list, for the filter bar. */
export const useItemOptions = () => useQuery({ queryKey: keys.catalog.options, queryFn: () => api.get("/api/v1/items/options"), staleTime: 60_000 });

/** One page of medicines. The previous page stays on screen while the next loads (no flicker while typing). */
export function useItems(filter: ItemFilter, page: number) {
  return useQuery({
    queryKey: keys.catalog.list(filter, page),
    queryFn: () => api.get("/api/v1/items", { query: { ...filter, page, size: ITEM_PAGE_SIZE } }),
    placeholderData: keepPreviousData,
  });
}

/** Downloads the filtered list as a CSV with the signed-in session (a plain link would carry no token). Nothing is cached. */
export const useExportItems = () => useMutation({ mutationFn: (filter: ItemFilter & { format: "CSV" | "XLSX" }) => api.download("/api/v1/items/export", { query: filter }) });

// ---------------------------------------------------------------- one medicine (Edit medicine, CAT-01)

/** One medicine with its version (sent back as If-Match when saving). */
export const useItem = (id: string) =>
  useQuery({ queryKey: keys.catalog.detail(id), queryFn: () => api.get("/api/v1/items/{id}", { params: { id } }), enabled: Boolean(id) });

/** CAT-21: the US drug label of each salt, reference only. The server keeps it for days, so it is not asked for again here either. */
export const useDrugReference = (id: string) =>
  useQuery({ queryKey: keys.catalog.drugReference(id), queryFn: () => api.get("/api/v1/items/{id}/drug-reference", { params: { id } }), enabled: Boolean(id), staleTime: 60 * 60_000, retry: false });

/** Medicines with the same salts, strengths and dosage form (Substitute medicines, CAT-09). Reloads after a save (same key prefix as the list). */
export const useItemSubstitutes = (id: string) =>
  useQuery({ queryKey: keys.catalog.substitutes(id), queryFn: () => api.get("/api/v1/items/{id}/substitutes", { params: { id } }), enabled: Boolean(id) });

/** Who changed this medicine, newest first (Medicine details, CAT-20). Reloads after a save (the list invalidation covers it). */
export const useItemHistory = (id: string) =>
  useQuery({ queryKey: keys.catalog.history(id), queryFn: () => api.get("/api/v1/items/{id}/history", { params: { id } }), enabled: Boolean(id) });

/** Saves the whole medicine under its version; the list, options and this medicine reload afterwards. */
export function useUpdateItem() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: ({ id, body, version }: { id: string; body: ItemUpdateRequest; version: number }) =>
      api.put("/api/v1/items/{id}", { params: { id }, body, ifMatch: version }),
    onSuccess: (item) => {
      if (item.id) qc.setQueryData(keys.catalog.detail(item.id), item);
      void qc.invalidateQueries({ queryKey: keys.catalog.all, predicate: (q) => q.queryKey[1] !== "detail" });
    },
  });
}

// ---------------------------------------------------------------- item merge (CAT-11)

export const MERGE_PICK_SIZE = 8;

/** Active medicines matching `q` (2+ letters, already tidied by `searchTerm`) for a picker; nothing is asked until there is a search. */
export const useItemPick = (q: string | undefined) =>
  useQuery({
    queryKey: keys.catalog.pick(q ?? ""),
    queryFn: () => api.get("/api/v1/items", { query: { q, status: "ACTIVE", page: 0, size: MERGE_PICK_SIZE } }),
    enabled: Boolean(q),
    placeholderData: keepPreviousData,
  });

/** Merges `mergeId` into `keepId` under the versions the person saw. Final, so it is never optimistic: every list and both details reload afterwards. */
export function useMergeItems() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (body: ItemMergeForm) => api.post("/api/v1/items/merge", { body }),
    onSuccess: (result) => {
      if (result.item?.id) qc.setQueryData(keys.catalog.detail(result.item.id), result.item);
      void qc.invalidateQueries({ queryKey: keys.catalog.all });
    },
  });
}

// ---------------------------------------------------------------- categories and storage (CAT-06)

/** Every category and therapeutic class (both kinds, active and inactive): the tree is small, so one call. */
export const useCategories = () => useQuery({ queryKey: keys.catalog.categories, queryFn: () => api.get("/api/v1/item-categories") });

export function useCreateCategory() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (body: NewCategoryRequest) => api.post("/api/v1/item-categories", { body }),
    onSuccess: () => qc.invalidateQueries({ queryKey: keys.catalog.categories }),
  });
}

/** Rename or make active / inactive, under the group's version. */
export function useUpdateCategory() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: ({ id, body, version }: { id: string; body: CategoryUpdateRequest; version: number }) =>
      api.put("/api/v1/item-categories/{id}", { params: { id }, body, ifMatch: version }),
    onSuccess: () => qc.invalidateQueries({ queryKey: keys.catalog.categories }),
  });
}

export const useStorageConditions = () => useQuery({ queryKey: keys.catalog.storage, queryFn: () => api.get("/api/v1/storage-conditions") });

export const COLD_CHAIN_PAGE_SIZE = 25;

/** Medicines whose storage condition is cold chain (INV-14), by condition then name; the previous page stays while the next loads. */
export function useColdChainItems(filter: { q?: string; storageConditionId?: string; includeInactive?: boolean }, page: number, enabled = true) {
  return useQuery({
    queryKey: keys.catalog.coldChain(filter, page),
    queryFn: () => api.get("/api/v1/cold-chain-items", { query: { ...filter, page, size: COLD_CHAIN_PAGE_SIZE } }),
    placeholderData: keepPreviousData,
    enabled,
  });
}

export function useCreateStorageCondition() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (body: StorageConditionRequest) => api.post("/api/v1/storage-conditions", { body }),
    onSuccess: () => qc.invalidateQueries({ queryKey: keys.catalog.storage }),
  });
}

export function useUpdateStorageCondition() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: ({ id, body, version }: { id: string; body: StorageConditionRequest; version: number }) =>
      api.put("/api/v1/storage-conditions/{id}", { params: { id }, body, ifMatch: version }),
    onSuccess: () => qc.invalidateQueries({ queryKey: keys.catalog.storage }),
  });
}

// ---------------------------------------------------------------- salts and compositions (CAT-15)

export const SALT_PAGE_SIZE = 25;

/** Filters as the screen holds them: a search text and whether inactive ones show too (undefined = active only). */
export type SaltFilter = { q?: string; active?: boolean };

/** The units a strength can be given in (platform list). */
export const useSaltOptions = () => useQuery({ queryKey: keys.catalog.saltOptions, queryFn: () => api.get("/api/v1/salts/options"), staleTime: 300_000 });

export function useSalts(filter: SaltFilter, page: number, size = SALT_PAGE_SIZE) {
  return useQuery({
    queryKey: keys.catalog.salts({ ...filter, size }, page),
    queryFn: () => api.get("/api/v1/salts", { query: { ...filter, page, size } }),
    placeholderData: keepPreviousData,
  });
}

export function useCompositions(filter: SaltFilter, page: number) {
  return useQuery({
    queryKey: keys.catalog.compositions(filter, page),
    queryFn: () => api.get("/api/v1/compositions", { query: { ...filter, page, size: SALT_PAGE_SIZE } }),
    placeholderData: keepPreviousData,
  });
}

/** Salts, compositions and every picker list reload after any change here (a salt rename shows in compositions). */
const SALT_PREFIXES = ["salts", "compositions"] as const;
function useSaltInvalidation() {
  const qc = useQueryClient();
  return () => qc.invalidateQueries({ queryKey: keys.catalog.all, predicate: (q) => SALT_PREFIXES.includes(q.queryKey[1] as (typeof SALT_PREFIXES)[number]) });
}

export function useCreateSalt() {
  const done = useSaltInvalidation();
  return useMutation({ mutationFn: (body: NewSaltRequest) => api.post("/api/v1/salts", { body }), onSuccess: done });
}

export function useUpdateSalt() {
  const done = useSaltInvalidation();
  return useMutation({
    mutationFn: ({ id, body, version }: { id: string; body: SaltUpdateRequest; version: number }) => api.put("/api/v1/salts/{id}", { params: { id }, body, ifMatch: version }),
    onSuccess: done,
  });
}

export function useCreateComposition() {
  const done = useSaltInvalidation();
  return useMutation({ mutationFn: (body: NewCompositionRequest) => api.post("/api/v1/compositions", { body }), onSuccess: done });
}

export function useSetCompositionActive() {
  const done = useSaltInvalidation();
  return useMutation({
    mutationFn: ({ id, active, version }: { id: string; active: boolean; version: number }) => api.put("/api/v1/compositions/{id}", { params: { id }, body: { active }, ifMatch: version }),
    onSuccess: done,
  });
}

// ---------------------------------------------------------------- brands (CAT-16)

export const BRAND_PAGE_SIZE = 25;

/** Filters as the screen holds them: a search text, a company (manufacturer or marketer) and active / inactive. */
export type BrandFilter = { q?: string; companyId?: string; active?: boolean };

/** Every active manufacturer, for the brand form and the company filter. */
export const useBrandOptions = () => useQuery({ queryKey: keys.catalog.brandOptions, queryFn: () => api.get("/api/v1/brands/options"), staleTime: 60_000 });

export function useBrands(filter: BrandFilter, page: number) {
  return useQuery({
    queryKey: keys.catalog.brands(filter, page),
    queryFn: () => api.get("/api/v1/brands", { query: { ...filter, page, size: BRAND_PAGE_SIZE } }),
    placeholderData: keepPreviousData,
  });
}

export function useCreateBrand() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (body: NewBrandRequest) => api.post("/api/v1/brands", { body }),
    onSuccess: () => qc.invalidateQueries({ queryKey: keys.catalog.all, predicate: (q) => q.queryKey[1] === "brands" }),
  });
}

export function useUpdateBrand() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: ({ id, body, version }: { id: string; body: BrandUpdateRequest; version: number }) => api.put("/api/v1/brands/{id}", { params: { id }, body, ifMatch: version }),
    onSuccess: () => qc.invalidateQueries({ queryKey: keys.catalog.all, predicate: (q) => q.queryKey[1] === "brands" }),
  });
}

// ---------------------------------------------------------------- manufacturers and marketers (CAT-16)

export const MANUFACTURER_PAGE_SIZE = 25;

/** Filters as the screen holds them: a search text, makers or marketers only, active / inactive. */
export type ManufacturerFilter = { q?: string; role?: "MANUFACTURER" | "MARKETER"; active?: boolean };

export function useManufacturers(filter: ManufacturerFilter, page: number) {
  return useQuery({
    queryKey: keys.catalog.manufacturers(filter, page),
    queryFn: () => api.get("/api/v1/manufacturers", { query: { ...filter, page, size: MANUFACTURER_PAGE_SIZE } }),
    placeholderData: keepPreviousData,
  });
}

/** Companies to choose from in a `SearchPicker`: all of them until something is typed. */
export const useManufacturerPick = (text: string) =>
  usePickList({ key: [...keys.catalog.all, "manufacturerPick"], text, fetchPage: (q, page, size) => api.get("/api/v1/manufacturers", { query: { q, active: true, page, size } }) });

/** A company change also changes the pickers that list companies (brands, medicines), so everything in catalog reloads. */
function useCompanyInvalidation() {
  const qc = useQueryClient();
  return () => qc.invalidateQueries({ queryKey: keys.catalog.all });
}

export function useCreateManufacturer() {
  const done = useCompanyInvalidation();
  return useMutation({ mutationFn: (body: ManufacturerRequest) => api.post("/api/v1/manufacturers", { body }), onSuccess: done });
}

export function useUpdateManufacturer() {
  const done = useCompanyInvalidation();
  return useMutation({
    mutationFn: ({ id, body, version }: { id: string; body: ManufacturerRequest; version: number }) => api.put("/api/v1/manufacturers/{id}", { params: { id }, body, ifMatch: version }),
    onSuccess: done,
  });
}

// ---------------------------------------------------------------- drug classification (CAT-03)

/** Every drug schedule with what the pharmacy recorded for it (nothing is confirmed by default). */
export const useDrugSchedules = () => useQuery({ queryKey: keys.catalog.schedules, queryFn: () => api.get("/api/v1/drug-schedules") });

export function useUpdateDrugSchedule() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: ({ code, body, version }: { code: string; body: ScheduleRuleRequest; version: number }) => api.put("/api/v1/drug-schedules/{code}", { params: { code }, body, ifMatch: version }),
    onSuccess: () => qc.invalidateQueries({ queryKey: keys.catalog.schedules }),
  });
}

// ---------------------------------------------------------------- units (CAT-17)

export const UNIT_PAGE_SIZE = 50;

/** Filters as the screen holds them: a search text (code or name) and active / inactive. */
export type UnitFilter = { q?: string; active?: boolean };

export function useUnits(filter: UnitFilter, page: number) {
  return useQuery({
    queryKey: keys.catalog.units(filter, page),
    queryFn: () => api.get("/api/v1/units", { query: { ...filter, page, size: UNIT_PAGE_SIZE } }),
    placeholderData: keepPreviousData,
  });
}

/** Units feed other pickers (salt strengths, medicines), so everything in catalog reloads after a change. */
function useUnitInvalidation() {
  const qc = useQueryClient();
  return () => qc.invalidateQueries({ queryKey: keys.catalog.all });
}

export function useCreateUnit() {
  const done = useUnitInvalidation();
  return useMutation({ mutationFn: (body: NewUnitRequest) => api.post("/api/v1/units", { body }), onSuccess: done });
}

export function useUpdateUnit() {
  const done = useUnitInvalidation();
  return useMutation({
    mutationFn: ({ id, body, version }: { id: string; body: UnitUpdateRequest; version: number }) => api.put("/api/v1/units/{id}", { params: { id }, body, ifMatch: version }),
    onSuccess: done,
  });
}

// ---------------------------------------------------------------- unit conversions (CAT-17)

export const useUnitConversions = () => useQuery({ queryKey: keys.catalog.unitConversions, queryFn: () => api.get("/api/v1/unit-conversions") });

/** Active units for the two pickers of the add form (the API's largest page is 200). */
export const useUnitChoices = (enabled: boolean) =>
  useQuery({ queryKey: keys.catalog.unitChoices, queryFn: () => api.get("/api/v1/units", { query: { active: true, page: 0, size: 200 } }), enabled });

/** Conversions feed purchase, stock and billing later, so everything in catalog reloads after a change. */
function useConversionInvalidation() {
  const qc = useQueryClient();
  return () => qc.invalidateQueries({ queryKey: keys.catalog.all });
}

export function useCreateUnitConversion() {
  const done = useConversionInvalidation();
  return useMutation({ mutationFn: (body: NewUnitConversionRequest) => api.post("/api/v1/unit-conversions", { body }), onSuccess: done });
}

/** Sends the version the conversion was read at as If-Match. Reloads also after a failed save: a 409 means it changed. */
export function useUpdateUnitConversion() {
  const done = useConversionInvalidation();
  return useMutation({
    mutationFn: ({ id, factor, version }: { id: string; factor: string; version: number }) => api.put("/api/v1/unit-conversions/{id}", { params: { id }, body: { factor }, ifMatch: version }),
    onSettled: done,
  });
}

export function useDeleteUnitConversion() {
  const done = useConversionInvalidation();
  return useMutation({ mutationFn: (id: string) => api.delete("/api/v1/unit-conversions/{id}", { params: { id } }), onSuccess: done });
}

/** The latest `size` changes to one medicine, newest first (Medicine history, CAT-19). Shares the history key prefix, so a save reloads it. */
export const useItemHistoryPage = (id: string, size: number) =>
  useQuery({ queryKey: [...keys.catalog.history(id), size] as const, queryFn: () => api.get("/api/v1/items/{id}/history", { params: { id }, query: { size } }), enabled: Boolean(id) });

// ---------------------------------------------------------------- discontinued items (CAT-28)

export const DISCONTINUED_PAGE_SIZE = 25;

/** Discontinued medicines, newest date first. `q` is already 2+ letters or undefined. */
export function useDiscontinuedItems(q: string | undefined, page: number) {
  return useQuery({
    queryKey: keys.catalog.discontinued(q, page),
    queryFn: () => api.get("/api/v1/items/discontinued", { query: { q, page, size: DISCONTINUED_PAGE_SIZE } }),
    placeholderData: keepPreviousData,
  });
}

/** Active medicines matching `q` (2+ letters) for the pickers in the Discontinue dialog; nothing is asked until there is a search. */
export function useItemPicker(q: string | undefined) {
  return useQuery({
    queryKey: keys.catalog.list({ q, status: "ACTIVE", picker: "discontinue" }, 0),
    queryFn: () => api.get("/api/v1/items", { query: { q, status: "ACTIVE", page: 0, size: ITEM_PAGE_SIZE } }),
    enabled: Boolean(q),
    placeholderData: keepPreviousData,
  });
}

/** A medicine's discontinuation changes the list, the medicine list's badge and the details page, so catalog reloads. */
function useDiscontinuationInvalidation() {
  const qc = useQueryClient();
  return () => qc.invalidateQueries({ queryKey: keys.catalog.all });
}

/** After a 409 the list reloads too, so the next try carries the current version. */
function useConflictReload() {
  const reload = useDiscontinuationInvalidation();
  return (e: unknown) => {
    if (isVersionConflict(e)) void reload();
  };
}

/** Marks a medicine discontinued, or changes the date, reason or replacement, under the medicine's version. */
export function useMarkDiscontinued() {
  const done = useDiscontinuationInvalidation();
  const onError = useConflictReload();
  return useMutation({
    mutationFn: ({ id, body, version }: { id: string; body: DiscontinueRequest; version: number }) =>
      api.put("/api/v1/items/{id}/discontinuation", { params: { id }, body, ifMatch: version }),
    onSuccess: done,
    onError,
  });
}

/** Puts a discontinued medicine back in use (clears the date, reason and replacement). */
export function useResumeItem() {
  const done = useDiscontinuationInvalidation();
  const onError = useConflictReload();
  return useMutation({
    mutationFn: ({ id, version }: { id: string; version: number }) => api.post("/api/v1/items/{id}/resume", { params: { id }, ifMatch: version }),
    onSuccess: done,
    onError,
  });
}
