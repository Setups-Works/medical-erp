"use client";

import { useMemo } from "react";
import { useQuery } from "@tanstack/react-query";
import { api } from "@/lib/api";
import { keys } from "@/lib/query/keys";
import { useSessionUser } from "@/lib/session";

/** A failed answer is asked for again on its own, so nobody has to reload to get their menu back. */
const RETRY_MS = 15_000;

/**
 * What the signed-in person may do (`module.resource.action`, ADR-0014), from GET /auth/me. `isKnown` is false until the server has
 * answered: `has` says no to everything until then, which must not be taken for "may do nothing". Only for hiding what they
 * can't use: the API checks every call again. Never check role names.
 */
export function usePermissions() {
  const user = useSessionUser();
  const me = useQuery({ queryKey: [...keys.me, user?.id ?? ""], queryFn: () => api.get("/api/v1/auth/me"), enabled: Boolean(user), staleTime: 5 * 60_000, refetchInterval: (q) => (q.state.status === "error" && !q.state.data ? RETRY_MS : false) });
  const { isPending, isError, refetch } = me;
  const isKnown = me.data !== undefined;
  const permissions = me.data?.permissions;
  // The same function until the permissions change: the sidebar and the desktop menu are built from it, which is slow work to repeat on every render.
  const has = useMemo(() => {
    const granted = new Set(permissions ?? []);
    return (permission: string) => granted.has(permission);
  }, [permissions]);
  return useMemo(() => ({ isPending, isError, isKnown, has, refetch }), [isPending, isError, isKnown, has, refetch]);
}
