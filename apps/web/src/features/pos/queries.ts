"use client";

import { keepPreviousData, useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import type { CounterPayment, HeldBillHoldRequest, PosBillRequest, PosConvertRequest, PosItem, ServiceItemRequest } from "@marunthagam/api-client";
import { api } from "@/lib/api";
import { syncNow } from "@/features/offline/sync";
import { keys } from "@/lib/query/keys";

/** Counter preferences for the POS screen; sales.invoice.view is sufficient for this read-only list. */
export function usePosCounters(enabled: boolean) {
  return useQuery({
    queryKey: [...keys.devices.counters, "pos"],
    queryFn: () => api.get("/api/v1/sync/counters", { query: { active: true, page: 0, size: 200 } }),
    enabled,
    retry: false,
  });
}

export const usePosOptions = (enabled: boolean) =>
  useQuery({ queryKey: keys.pos.options, queryFn: () => api.get("/api/v1/pos/options"), enabled });

/** Medicines with their sellable batches. Never cached for long: stock moves with every bill at every counter. */
export const usePosItems = (branchId: string | undefined, q: string) =>
  useQuery({
    queryKey: keys.pos.items(branchId ?? "", q),
    queryFn: () => api.get("/api/v1/pos/items", { query: { q, branchId } }),
    enabled: q.trim().length >= 2,
    staleTime: 0,
    placeholderData: keepPreviousData,
    retry: false,
  });

/** The server prices the bill: the screen never adds up money itself. */
export const usePosQuote = (bill: PosBillRequest | null, approvalKey?: string) =>
  useQuery({
    queryKey: keys.pos.quote(bill, approvalKey),
    queryFn: () => api.post("/api/v1/pos/quote", { body: bill!, query: { approvalKey } }),
    enabled: bill !== null,
    placeholderData: keepPreviousData,
    retry: false,
    // While a manager is asked about this bill's discount, look again every few seconds: the quote works once it is approved (POS-21).
    refetchInterval: (q) => (approvalKey && q.state.status === "error" ? 4000 : false),
  });

/** Asks a manager to allow this bill's discount above the limit; the bill's own client id is what the approval is tied to. */
export function useAskDiscountApproval() {
  return useMutation({ mutationFn: (body: { billKey: string; branchId?: string; percent: string }) => api.post("/api/v1/approvals/discount", { body }) });
}

/** One Idempotency-Key per bill: a retry after a lost connection returns the same bill instead of a second one. */
/** NTF-03: the saved bill goes to its customer on WhatsApp. The API checks consent, the number and the connection. */
export const useShareBill = () =>
  useMutation({ mutationFn: (invoiceId: string) => api.post("/api/v1/crm/invoice-shares", { body: { invoiceId } }) });

/** POS-08: whether the business's own Razorpay account can take this counter's payments. */
export const useCounterGateway = (enabled: boolean) =>
  useQuery({ queryKey: keys.pos.gateway, queryFn: () => api.get("/api/v1/counter-payments/gateway"), enabled, retry: false });

export const useAskCounterPayment = () =>
  useMutation({ mutationFn: ({ branchId, amount, key }: { branchId: string; amount: string; key: string }) => api.post("/api/v1/counter-payments", { body: { branchId, amount }, idempotencyKey: key }) });

/** Reads the payment back from Razorpay every few seconds until it is paid or ended. */
export const useCounterPayment = (asked: CounterPayment | null) =>
  useQuery({
    queryKey: keys.pos.payment(asked?.id ?? ""),
    queryFn: () => api.post("/api/v1/counter-payments/{id}/check", { params: { id: asked!.id! } }),
    enabled: asked?.status === "WAITING",
    refetchInterval: (q) => ((q.state.data?.status ?? "WAITING") === "WAITING" ? 3000 : false),
    refetchOnWindowFocus: (q) => (q.state.data?.status ?? "WAITING") === "WAITING",
    retry: false,
  });

export const cancelCounterPayment = (id: string) => api.post("/api/v1/counter-payments/{id}/cancel", { params: { id } });

export function usePostBill() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: ({ body, key }: { body: PosBillRequest; key: string }) => api.post("/api/v1/pos/bills", { body, idempotencyKey: key }),
    // Without a network it must fail, not wait: the desktop counter then keeps the bill.
    networkMode: "always",
    onSuccess: () => {
      // Stock has moved, so the offline copy is taken again.
      void syncNow(true);
      void qc.invalidateQueries({ queryKey: keys.pos.all });
      void qc.invalidateQueries({ queryKey: keys.sales.all });
    },
  });
}

/** What to warn about when a customer is chosen for a sale: a GSTIN the portal showed as cancelled or suspended (PTY-15). */
export function useSaleCheck(customerId: string) {
  return useQuery({
    queryKey: keys.pos.saleCheck(customerId),
    queryFn: () => api.get("/api/v1/customers/{id}/sale-check", { params: { id: customerId } }),
    enabled: Boolean(customerId),
    retry: false,
  });
}

/** The open held bills of the counter's branch, newest first: a branch may hold 50, so one page is all of them. */
export const useBranchHeldBills = (branchId: string | undefined, enabled: boolean) =>
  useQuery({
    queryKey: keys.heldBills.list({ status: "HELD", branchId }, 0),
    queryFn: () => api.get("/api/v1/sales/held-bills", { query: { status: "HELD", branchId, page: 0, size: 100 } }),
    enabled: enabled && Boolean(branchId),
    retry: false,
  });

export function useHoldBill() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: ({ body, key }: { body: HeldBillHoldRequest; key: string }) => api.post("/api/v1/sales/held-bills", { body, idempotencyKey: key }),
    onSuccess: () => qc.invalidateQueries({ queryKey: keys.heldBills.all }),
  });
}

/** A held bill with each of its medicines as the counter sells it now (stock, price, batches). Changes nothing. */
export function useOpenHeldBill() {
  return useMutation({
    mutationFn: async ({ id, branchId }: { id: string; branchId: string | undefined }) => {
      const bill = await api.get("/api/v1/sales/held-bills/{id}", { params: { id } });
      const names = new Map((bill.lines ?? []).map((l) => [l.itemId ?? "", l.itemName ?? ""]));
      const items = new Map<string, PosItem>();
      await Promise.all([...names].map(async ([itemId, name]) => {
        const found = await api.get("/api/v1/pos/items", { query: { q: name.slice(0, 100), branchId } });
        const item = found.items?.find((i) => i.id === itemId);
        if (item) items.set(itemId, item);
      }));
      return { bill, items };
    },
  });
}

/** POS-16: medicines with the same salts, strength and form. */
export const usePosSubstitutes = (branchId: string | undefined, itemId: string) =>
  useQuery({
    queryKey: keys.pos.substitutes(branchId ?? "", itemId),
    queryFn: () => api.get("/api/v1/pos/items/{itemId}/substitutes", { params: { itemId }, query: { branchId } }),
    staleTime: 0,
    retry: false,
  });

/** POS-17: fetched only when asked, so a customer's history isn't loaded for every bill. */
export function useLastBill() {
  return useMutation({
    mutationFn: ({ partyId, branchId }: { partyId: string; branchId?: string }) =>
      api.get("/api/v1/pos/customers/{partyId}/last-bill", { params: { partyId }, query: { branchId } }),
  });
}

/** MKT-05: what the chosen customer last paid for the medicines on the bill. */
export const useLastRates = (partyId: string, itemIds: string[]) =>
  useQuery({
    queryKey: keys.pos.lastRates(partyId, itemIds),
    queryFn: () => api.get("/api/v1/pos/customers/{partyId}/last-rates", { params: { partyId }, query: { itemId: itemIds } }),
    enabled: partyId !== "" && itemIds.length > 0,
    placeholderData: keepPreviousData,
    retry: false,
  });

/** POS-05: the business's active doctors, for a bill without a prescription. */
export const usePosDoctors = (q: string) =>
  useQuery({
    queryKey: keys.pos.doctors(q),
    queryFn: () => api.get("/api/v1/pos/doctors", { query: { q: q || undefined } }),
    placeholderData: keepPreviousData,
    retry: false,
  });

/** CMP-13: allergy, same-salt and interaction warnings. Asked once per set of medicines, because each look at a profile is logged. */
export const usePosSafety = (partyId: string, itemIds: string[], enabled: boolean) =>
  useQuery({
    queryKey: keys.pos.safety(partyId, itemIds),
    queryFn: () => api.post("/api/v1/pos/safety", { body: { partyId: partyId || undefined, itemIds } }),
    enabled: enabled && itemIds.length > 0,
    staleTime: 5 * 60_000,
    retry: false,
  });

/** POS-23: cheaper medicines with the same salts for the lines of this bill. */
export const usePosConversions = (request: PosConvertRequest) =>
  useQuery({
    queryKey: keys.pos.conversions(request),
    queryFn: () => api.post("/api/v1/pos/conversions", { body: request }),
    staleTime: 0,
    retry: false,
  });

/** CAT-22: what is known about a scanned code that no medicine has. */
export const useUnknownBarcode = (code: string) =>
  useQuery({
    queryKey: keys.pos.unknownBarcode(code),
    queryFn: () => api.get("/api/v1/pos/unknown-barcode", { query: { code } }),
    retry: false,
  });

/** POS-30: walk-in mobiles seen more than once that are not customers yet. */
export const useRepeatWalkIns = () =>
  useQuery({ queryKey: keys.pos.repeatWalkIns, queryFn: () => api.get("/api/v1/pos/repeat-walk-ins"), staleTime: 0, retry: false });

/** `active` false lists the switched-off services too, for whoever manages them. */
export const useServiceItems = (active: boolean) =>
  useQuery({ queryKey: keys.pos.services(active), queryFn: () => api.get("/api/v1/service-items", { query: { active } }), retry: false });

/** Adds a service, or changes one (id and version given). Bills already made keep the name, SAC and rate they were billed with. */
export function useSaveServiceItem() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: ({ id, version, service }: { id?: string; version?: number; service: ServiceItemRequest }) =>
      id ? api.put("/api/v1/service-items/{id}", { params: { id }, body: { service, version: version ?? 0 } }) : api.post("/api/v1/service-items", { body: service }),
    onSuccess: () => qc.invalidateQueries({ queryKey: keys.pos.all }),
  });
}
