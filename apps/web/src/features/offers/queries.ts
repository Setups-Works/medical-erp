import { keepPreviousData, useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import type { OfferRequest } from "@marunthagam/api-client";
import { api } from "@/lib/api";
import { keys } from "@/lib/query/keys";

export const OFFER_PAGE_SIZE = 25;
export type OfferFilter = { q?: string; state?: string; coupon?: boolean; flash?: boolean };

export const useOffers = (filter: OfferFilter, page: number) =>
  useQuery({
    queryKey: keys.offers.list(filter, page),
    queryFn: () => api.get("/api/v1/offers", { query: { ...filter, page, size: OFFER_PAGE_SIZE } }),
    placeholderData: keepPreviousData,
  });

export const useOfferOptions = (enabled: boolean) => useQuery({ queryKey: keys.offers.options, queryFn: () => api.get("/api/v1/offers/options"), enabled });

/** Without dates the API answers for this month and says which days it used. */
export const useOfferUsage = (from: string, to: string) =>
  useQuery({
    queryKey: keys.offers.usage(from, to),
    queryFn: () => api.get("/api/v1/offers/usage", { query: { from: from || undefined, to: to || undefined } }),
    placeholderData: keepPreviousData,
  });

/** Adds an offer (no version) or changes one. */
export function useSaveOffer() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: ({ id, version, body }: { id: string; version?: number; body: OfferRequest }) =>
      version === undefined ? api.post("/api/v1/offers", { body: { ...body, id } }) : api.put("/api/v1/offers/{id}", { params: { id }, body, ifMatch: version }),
    onSuccess: () => qc.invalidateQueries({ queryKey: keys.offers.all }),
  });
}
