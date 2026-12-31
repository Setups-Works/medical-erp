"use client";

import { useMemo } from "react";
import { useQuery } from "@tanstack/react-query";
import { api } from "@/lib/api";
import { keys } from "@/lib/query/keys";
import { useSessionUser } from "@/lib/session";

/**
 * What the signed-in person may do (`module.resource.action`, ADR-0014), from GET /auth/me. Only for hiding what they
 * can't use: the API checks every call again. Never check role names.
 */
export function usePermissions() {
  const user = useSessionUser();
  const me = useQuery({ queryKey: [...keys.me, user?.id ?? ""], queryFn: () => api.get("/api/v1/auth/me"), enabled: Boolean(user), staleTime: 5 * 60_000 });
  const { isPending, isError } = me;
  const permissions = me.data?.permissions;
  // The same function until the permissions change: the sidebar and the desktop menu are built from it, which is slow work to repeat on every render.
  const has = useMemo(() => {
    const granted = new Set(permissions ?? []);
    return (permission: string) => granted.has(permission);
  }, [permissions]);
  return useMemo(() => ({ isPending, isError, has }), [isPending, isError, has]);
}
