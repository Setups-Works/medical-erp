"use client";

import { keepPreviousData, useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { api } from "@/lib/api";
import { keys } from "@/lib/query/keys";

// ---------------------------------------------------------------- Customer support tickets (CRM-07)

export const TICKET_PAGE_SIZE = 20;
export type TicketFilter = { status: string; priority: string; q: string };

export const useTicketOptions = (enabled: boolean) => useQuery({ queryKey: keys.tickets.options, queryFn: () => api.get("/api/v1/crm/tickets/options"), enabled });
export const useTickets = (f: TicketFilter, page: number, enabled: boolean) =>
  useQuery({ queryKey: keys.tickets.list(f, page), queryFn: () => api.get("/api/v1/crm/tickets", { query: { status: f.status || undefined, priority: f.priority || undefined, q: f.q || undefined, page, size: TICKET_PAGE_SIZE } }), placeholderData: keepPreviousData, enabled });
export const useTicket = (id: string) => useQuery({ queryKey: keys.tickets.one(id), queryFn: () => api.get("/api/v1/crm/tickets/{id}", { params: { id } }), enabled: id !== "" });

function useWrite<T, R>(fn: (v: T) => Promise<R>) {
  const qc = useQueryClient();
  return useMutation({ mutationFn: fn, onSettled: () => { void qc.invalidateQueries({ queryKey: keys.tickets.all }); } });
}

export type NewTicketBody = { id: string; partyId?: string; contact: string; billNo?: string; subject: string; description: string; category: string; priority: string; assigneeId?: string };
export type TicketChangeBody = { subject: string; description: string; category: string; priority: string; status: string; assigneeId?: string; resolution?: string };
export const useOpenTicket = () => useWrite((body: NewTicketBody) => api.post("/api/v1/crm/tickets", { body }));
export const useChangeTicket = () => useWrite(({ id, version, body }: { id: string; version: number; body: TicketChangeBody }) => api.put("/api/v1/crm/tickets/{id}", { params: { id }, body, ifMatch: version }));
export const useAddTicketNote = () => useWrite(({ ticketId, id, body }: { ticketId: string; id: string; body: string }) => api.post("/api/v1/crm/tickets/{id}/notes", { params: { id: ticketId }, body: { id, body } }));
