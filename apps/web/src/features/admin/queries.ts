"use client";

import { keepPreviousData, useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import type { NewNumberSeriesRequest, NewRoleRequest, NumberSeriesUpdateRequest, RenameRoleRequest, RolePermissionsRequest } from "@marunthagam/api-client";
import { api } from "@/lib/api";
import { keys } from "@/lib/query/keys";

// ---------------------------------------------------------------- roles and permissions (identity /admin, PLT-07)

const r = keys.roles;

export const useRoles = () => useQuery({ queryKey: r.list, queryFn: () => api.get("/api/v1/admin/roles") });

export const useRole = (code: string | null) =>
  useQuery({ queryKey: r.detail(code ?? ""), queryFn: () => api.get("/api/v1/admin/roles/{code}", { params: { code: code ?? "" } }), enabled: Boolean(code) });

/** Every permission by module with the roles holding it: the role editor's checklist and the permission matrix. */
export const usePermissionCatalogue = () => useQuery({ queryKey: r.catalogue, queryFn: () => api.get("/api/v1/admin/permissions") });

/**
 * Any role change can move counts, permission lists and the signed-in person's own permissions (and the user
 * screen's role names), so everything role-related is refetched.
 */
function useRoleMutation<TVars, TResult>(fn: (vars: TVars) => Promise<TResult>) {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: fn,
    onSuccess: () => Promise.all([qc.invalidateQueries({ queryKey: r.all }), qc.invalidateQueries({ queryKey: keys.me }), qc.invalidateQueries({ queryKey: keys.users.all })]),
  });
}

export const useCreateRole = () => useRoleMutation((body: NewRoleRequest) => api.post("/api/v1/admin/roles", { body }));

export const useRenameRole = () =>
  useRoleMutation(({ code, body, version }: { code: string; body: RenameRoleRequest; version: number }) =>
    api.put("/api/v1/admin/roles/{code}", { params: { code }, body, ifMatch: version }),
  );

export const useSetRolePermissions = () =>
  useRoleMutation(({ code, body, version }: { code: string; body: RolePermissionsRequest; version: number }) =>
    api.put("/api/v1/admin/roles/{code}/permissions", { params: { code }, body, ifMatch: version }),
  );

export const useResetRole = () => useRoleMutation((code: string) => api.post("/api/v1/admin/roles/{code}/reset", { params: { code } }));

export const useArchiveRole = () => useRoleMutation((code: string) => api.delete("/api/v1/admin/roles/{code}", { params: { code } }));

/** One matrix cell: give or take one permission from one role. Idempotent on the API, so repeated clicks are safe. */
export const useSetGrant = () =>
  useRoleMutation(({ permission, role, granted }: { permission: string; role: string; granted: boolean }) =>
    granted
      ? api.put("/api/v1/admin/permissions/{permission}/roles/{role}", { params: { permission, role } })
      : api.delete("/api/v1/admin/permissions/{permission}/roles/{role}", { params: { permission, role } }),
  );

// ---------------------------------------------------------------- number series (tenancy /number-series, PLT-05)

export const SERIES_PAGE_SIZE = 50;

/** Filters as the screen holds them; undefined means "any". */
export type SeriesFilter = { branchId?: string; docType?: string; fyId?: string; active?: boolean };

/** Branches, document types and financial years for the filters and the form, and the length limit. */
export const useSeriesOptions = () => useQuery({ queryKey: keys.numberSeries.options, queryFn: () => api.get("/api/v1/number-series/options"), staleTime: 60_000 });

export function useNumberSeries(filter: SeriesFilter, page: number) {
  return useQuery({
    queryKey: keys.numberSeries.list(filter, page),
    queryFn: () => api.get("/api/v1/number-series", { query: { ...filter, page, size: SERIES_PAGE_SIZE } }),
    placeholderData: keepPreviousData,
  });
}

function useSeriesInvalidation() {
  const qc = useQueryClient();
  return () => qc.invalidateQueries({ queryKey: keys.numberSeries.all });
}

export function useCreateSeries() {
  const done = useSeriesInvalidation();
  return useMutation({ mutationFn: (body: NewNumberSeriesRequest) => api.post("/api/v1/number-series", { body }), onSuccess: done });
}

export function useUpdateSeries() {
  const done = useSeriesInvalidation();
  return useMutation({
    mutationFn: ({ id, body, version }: { id: string; body: NumberSeriesUpdateRequest; version: number }) => api.put("/api/v1/number-series/{id}", { params: { id }, body, ifMatch: version }),
    onSuccess: done,
  });
}
