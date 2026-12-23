"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { api } from "@/lib/api";
import { platformApi } from "@/lib/platformApi";
import { keys } from "@/lib/query/keys";

export const useHelpCentre = () => useQuery({ queryKey: keys.support.help, queryFn: () => api.get("/api/v1/support/help") });

export const useTickets = (staff: boolean) =>
  useQuery({ queryKey: keys.support.list(staff), queryFn: () => (staff ? platformApi.get("/api/v1/platform/support/tickets") : api.get("/api/v1/support/tickets")) });

export const useThread = (staff: boolean, id: string) =>
  useQuery({
    queryKey: keys.support.thread(staff, id),
    queryFn: () => (staff ? platformApi.get("/api/v1/platform/support/tickets/{id}", { params: { id } }) : api.get("/api/v1/support/tickets/{id}", { params: { id } })),
    enabled: Boolean(id),
  });

function useChange<V>(run: (v: V) => Promise<unknown>) {
  const qc = useQueryClient();
  return useMutation({ mutationFn: run, onSettled: () => qc.invalidateQueries({ queryKey: ["support"] }) });
}

export const useOpenTicket = () => useChange((v: { subject: string; priority: string; body: string }) => api.post("/api/v1/support/tickets", { body: v }));

export const useReply = (staff: boolean, id: string) =>
  useChange((v: { body: string; resolve: boolean }) =>
    staff ? platformApi.post("/api/v1/platform/support/tickets/{id}/messages", { params: { id }, body: v }) : api.post("/api/v1/support/tickets/{id}/messages", { params: { id }, body: v }),
  );

export const useEscalate = (id: string) => useChange(() => api.post("/api/v1/support/tickets/{id}/escalate", { params: { id } }));

export const useRate = (id: string) => useChange((v: { rating: number }) => api.post("/api/v1/support/tickets/{id}/rating", { params: { id }, body: v }));
