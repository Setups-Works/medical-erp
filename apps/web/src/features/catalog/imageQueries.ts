"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { api } from "@/lib/api";
import { keys } from "@/lib/query/keys";

// ---------------------------------------------------------------- medicine photos (CAT-13)

/** The photos of a medicine, main photo first, with the count and size limits. */
export const useItemImages = (itemId: string, enabled = true) =>
  useQuery({ queryKey: keys.catalog.images(itemId), queryFn: () => api.get("/api/v1/items/{itemId}/images", { params: { itemId } }), enabled: enabled && Boolean(itemId) });

/** One photo's bytes as a blob (the API needs the sign-in token, so an <img src> can't fetch it directly). */
export const useItemImageBlob = (itemId: string, imageId: string) =>
  useQuery({
    queryKey: keys.catalog.imageBlob(itemId, imageId),
    queryFn: async () => (await api.download("/api/v1/items/{itemId}/images/{imageId}/content", { params: { itemId, imageId } })).blob,
    staleTime: Infinity,
  });

/** Uploads one photo; the list reloads afterwards. */
export function useAddItemImage() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: ({ itemId, file }: { itemId: string; file: File }) => {
      const formData = new FormData();
      formData.append("file", file);
      return api.post("/api/v1/items/{itemId}/images", { params: { itemId }, formData });
    },
    onSuccess: (_image, vars) => qc.invalidateQueries({ queryKey: keys.catalog.images(vars.itemId) }),
  });
}

export function useRemoveItemImage() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: ({ itemId, imageId }: { itemId: string; imageId: string }) => api.delete("/api/v1/items/{itemId}/images/{imageId}", { params: { itemId, imageId } }),
    onSuccess: (_r, vars) => qc.invalidateQueries({ queryKey: keys.catalog.images(vars.itemId) }),
  });
}
