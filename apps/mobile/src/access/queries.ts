import { useQuery } from "@tanstack/react-query";
import { useMemo } from "react";
import { api } from "@/api/client";
import { useSession } from "@/api/session";
import { env } from "@/config/env";
import { type Edition, type Has, MENU, menuFor } from "./menu";

/** While the phone is locked nothing is asked: the answer would be a refusal. */
const useSignedIn = () => useSession().status === "signedIn";

const FIVE_MINUTES = 5 * 60_000;
/** A failed answer is asked for again on its own, so nobody has to reopen the app to get their menu. */
const RETRY_MS = 15_000;

export const useMe = () =>
  useQuery({
    queryKey: ["me"],
    enabled: useSignedIn(),
    queryFn: ({ signal }) => api.get("/api/v1/auth/me", { signal }),
    staleTime: FIVE_MINUTES,
    refetchInterval: (q) => (q.state.status === "error" && !q.state.data ? RETRY_MS : false),
  });

const useEdition = () => useQuery({ queryKey: ["edition"], enabled: useSignedIn(), queryFn: ({ signal }) => api.get("/api/v1/me/edition", { signal }), staleTime: FIVE_MINUTES });

const editionOf = (code: string | undefined): Edition => (code === "RETAIL" || code === "WHOLESALE" || code === "BOTH" ? code : null);

/** A store build shows only what works. Test builds show the whole menu, so each person's menu can be checked before every screen exists. */
const OFFERED = env.profile === "production" ? MENU.filter((e) => e.built) : MENU;

/**
 * What this person may open. `known` is false until the server has answered: that must not be taken for "may do nothing". Only for what
 * to show: the API checks every call again.
 */
export function useAccess() {
  const me = useMe();
  const business = useEdition();
  const permissions = me.data?.permissions;
  const edition = editionOf(business.data?.code);
  const has = useMemo<Has>(() => {
    const granted = new Set(permissions ?? []);
    return (p) => granted.has(p);
  }, [permissions]);
  const menu = useMemo(() => menuFor(has, edition, OFFERED), [has, edition]);
  const refetch = () => Promise.all([me.refetch(), business.refetch()]);
  return { known: !!me.data && !business.isPending, error: me.data ? null : me.error, has, edition, menu, refetch, refreshing: me.isRefetching || business.isRefetching };
}
