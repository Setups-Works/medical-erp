"use client";

import { useMemo } from "react";
import { useQuery } from "@tanstack/react-query";
import { editionAllows, type CompanyEdition, type NavItemSpec } from "@/config/nav";
import { NAV_ITEMS } from "@/config/nav.generated";
import { api } from "@/lib/api";
import { keys } from "@/lib/query/keys";

/** What this business sells as (retail, wholesale or both), from its firms. Everyone signed in may ask. */
export const useMyEdition = () => useQuery({ queryKey: keys.myEdition, queryFn: () => api.get("/api/v1/me/edition"), staleTime: 5 * 60_000 });

/** The edition the menus follow; null (both show) until the server has answered. */
export function useCompanyEdition(): CompanyEdition {
  return (useMyEdition().data?.code as CompanyEdition | undefined) ?? null;
}

/** The menu items of this business's edition, for command search and the `G` keys: the same pages the sidebar offers. */
export function useNavItems(): readonly NavItemSpec[] {
  const edition = useCompanyEdition();
  return useMemo(() => NAV_ITEMS.filter((i) => editionAllows(i.edition, edition)), [edition]);
}
