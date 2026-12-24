"use client";

import { useEffect } from "react";
import { keepPreviousData, useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { isApiError, type PortalMe, type PortalOrderRequest } from "@marunthagam/api-client";
import type { PortalSignInValues } from "@marunthagam/validation";
import { keys } from "@/lib/query/keys";
import { portalApi } from "@/lib/portalApi";

// ---------------------------------------------------------------- retailer portal, the retailer's side (WHS-10)

export const PORTAL_PAGE_SIZE = 20;
export type PortalLineInput = { itemId: string; qty: string };

export const isSignedOut = (e: unknown) => isApiError(e) && e.status === 401;

export const usePortalMe = (enabled: boolean) => useQuery({ queryKey: keys.portal.me, queryFn: () => portalApi.get("/api/v1/public/portal/me"), enabled, staleTime: 0, retry: false });

/** The session ended meanwhile: ask again who is signed in, and the sign-in shows. */
export function useSessionEnd(...errors: unknown[]) {
  const qc = useQueryClient();
  const ended = errors.some(isSignedOut);
  useEffect(() => {
    if (ended) void qc.invalidateQueries({ queryKey: keys.portal.me });
  }, [ended, qc]);
}

export const usePortalLink = (token: string) =>
  useQuery({ queryKey: keys.portal.link(token), queryFn: () => portalApi.get("/api/v1/public/portal/links/{token}", { params: { token } }), enabled: Boolean(token), retry: false, staleTime: Infinity });

/** Nothing of an earlier sign-in may stay. `me` itself is replaced, not removed: the screen is watching it. */
function useEnter() {
  const qc = useQueryClient();
  return (me: PortalMe) => {
    qc.removeQueries({ queryKey: keys.portal.all, predicate: (q) => q.queryKey[1] !== keys.portal.me[1] });
    qc.setQueryData(keys.portal.me, me);
  };
}

export function useUsePortalLink(token: string) {
  const enter = useEnter();
  return useMutation({ mutationFn: (password: string) => portalApi.post("/api/v1/public/portal/links/{token}", { params: { token }, body: { password } }), onSuccess: enter });
}

export function usePortalSignIn() {
  const enter = useEnter();
  return useMutation({ mutationFn: (body: PortalSignInValues) => portalApi.post("/api/v1/public/portal/sign-in", { body }), onSuccess: enter });
}

export function usePortalSignOut() {
  const qc = useQueryClient();
  return useMutation({ mutationFn: () => portalApi.post("/api/v1/public/portal/sign-out"), onSuccess: () => qc.resetQueries({ queryKey: keys.portal.all }) });
}

export const usePortalItems = (q: string | undefined) =>
  useQuery({ queryKey: keys.portal.items(q ?? ""), queryFn: () => portalApi.get("/api/v1/public/portal/items", { query: { q: q ?? "" } }), enabled: Boolean(q), staleTime: 0, retry: false });

export const usePortalQuote = (lines: PortalLineInput[]) =>
  useQuery({
    queryKey: keys.portal.quote(lines),
    queryFn: () => portalApi.post("/api/v1/public/portal/quote", { body: { lines } }),
    enabled: lines.length > 0,
    placeholderData: lines.length ? keepPreviousData : undefined,
    staleTime: 0,
    retry: false,
  });

export function usePlacePortalOrder() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: ({ body, idempotencyKey }: { body: PortalOrderRequest; idempotencyKey: string }) => portalApi.post("/api/v1/public/portal/orders", { body, idempotencyKey }),
    onSuccess: () => qc.invalidateQueries({ queryKey: keys.portal.orders }),
  });
}

export const usePortalOrders = (page: number) =>
  useQuery({ queryKey: keys.portal.orderList(page), queryFn: () => portalApi.get("/api/v1/public/portal/orders", { query: { page, size: PORTAL_PAGE_SIZE } }), placeholderData: keepPreviousData });

export const usePortalOrder = (id: string | null) =>
  useQuery({ queryKey: keys.portal.order(id ?? ""), queryFn: () => portalApi.get("/api/v1/public/portal/orders/{id}", { params: { id: id ?? "" } }), enabled: Boolean(id) });

export function useWithdrawPortalOrder() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: ({ id, reason }: { id: string; reason: string }) => portalApi.post("/api/v1/public/portal/orders/{id}/withdraw", { params: { id }, body: { reason } }),
    onSettled: () => qc.invalidateQueries({ queryKey: keys.portal.orders }),
  });
}

export const usePortalOutstanding = () => useQuery({ queryKey: keys.portal.outstanding, queryFn: () => portalApi.get("/api/v1/public/portal/outstanding") });
