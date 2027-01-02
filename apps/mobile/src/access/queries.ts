import { useQuery } from "@tanstack/react-query";
import { useMemo } from "react";
import { api } from "@/api/client";
import { useSession } from "@/api/session";
import { env } from "@/config/env";
import { withCopy } from "@/offline/copies";
import { accessTo, type Edition, entryOf, type Has, MENU, menuFor } from "./menu";

/** While the phone is locked nothing is asked: the answer would be a refusal. */
const useSignedIn = () => useSession().status === "signedIn";

const FIVE_MINUTES = 5 * 60_000;
/** After no answer it is asked for again on its own, so nobody has to reopen the app to get their menu. */
const RETRY_MS = 15_000;

const askMe = withCopy("me", (signal) => api.get("/api/v1/auth/me", { signal }));
const askEdition = withCopy("edition", (signal) => api.get("/api/v1/me/edition", { signal }));

export const useMe = () =>
  useQuery({
    queryKey: ["me"],
    enabled: useSignedIn(),
    queryFn: askMe,
    staleTime: FIVE_MINUTES,
    refetchInterval: (q) => (q.state.data ? !!q.state.data.savedAt : q.state.status === "error") && RETRY_MS,
  });

const useEdition = () => useQuery({ queryKey: ["edition"], enabled: useSignedIn(), queryFn: askEdition, staleTime: FIVE_MINUTES });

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
  const permissions = me.data?.data.permissions;
  const edition = editionOf(business.data?.data.code);
  const has = useMemo<Has>(() => {
    const granted = new Set(permissions ?? []);
    return (p) => granted.has(p);
  }, [permissions]);
  const menu = useMemo(() => menuFor(has, edition, OFFERED), [has, edition]);
  const roles = me.data?.data.roles;
  const refetch = () => Promise.all([me.refetch(), business.refetch()]);
  return {
    known: !!me.data && !business.isPending,
    error: me.data ? null : me.error,
    /** Set while there is no connection and the menu is the one from last time. */
    savedAt: me.data?.savedAt ?? null,
    has,
    edition,
    /** Only to show who somebody is. Never decide anything with a role: that is `has`. */
    roles,
    businessName: business.data?.data.businessName,
    menu,
    /** May a card lead to this screen? Like the menu, a store build offers only what is built. */
    offers: (path: string) => accessTo(path, has, edition) === "open" && OFFERED.includes(entryOf(path)!),
    refetch,
  };
}
