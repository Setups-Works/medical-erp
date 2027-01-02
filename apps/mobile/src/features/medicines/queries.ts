import { REFERENCE_MIN } from "@marunthagam/validation";
import { useMutation, useQuery } from "@tanstack/react-query";
import { api } from "@/api/client";

/** How many matches fit under the field before it gets in the way. */
const SHOWN = 8;

/** Matches in the Indian medicine reference. Never kept: each new text cancels the request before it. */
export const useReferenceSearch = (q: string) =>
  useQuery({
    queryKey: ["medicine-reference", q],
    queryFn: ({ signal }) => api.get("/api/v1/medicine-reference/search", { query: { q, limit: SHOWN }, signal }),
    enabled: q.length >= REFERENCE_MIN,
    retry: false,
    staleTime: 0,
    gcTime: 0,
  });

/** One product in full: the pack comes only with this. */
export const useReferenceProduct = () => useMutation({ mutationFn: (productId: string) => api.get("/api/v1/medicine-reference/products/{productId}", { params: { productId } }) });

/** Common pharmacy HSN codes and the business's own, each with its name and GST today. */
export const useHsnCodes = () => useQuery({ queryKey: ["hsn-codes"], queryFn: () => api.get("/api/v1/items/hsn-codes"), staleTime: 5 * 60_000 });
