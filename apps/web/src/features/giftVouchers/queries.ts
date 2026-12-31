import { keepPreviousData, useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import type { GiftVoucher, GiftVoucherSaleRequest } from "@marunthagam/api-client";
import { api } from "@/lib/api";
import { keys } from "@/lib/query/keys";

export const VOUCHER_PAGE_SIZE = 25;

// staleTime 0: a counter can spend a voucher at any moment, so a balance is asked for again whenever it is shown.
export const useVouchers = (filter: { q?: string; state?: string }, page: number, enabled: boolean) =>
  useQuery({
    queryKey: keys.giftVouchers.list(filter, page),
    queryFn: () => api.get("/api/v1/gift-vouchers", { query: { ...filter, page, size: VOUCHER_PAGE_SIZE } }),
    placeholderData: keepPreviousData,
    staleTime: 0,
    enabled,
  });

export const useVoucherOptions = (enabled: boolean) => useQuery({ queryKey: keys.giftVouchers.options, queryFn: () => api.get("/api/v1/gift-vouchers/options"), enabled });

export const useVoucher = (id: string) => useQuery({ queryKey: keys.giftVouchers.one(id), queryFn: () => api.get("/api/v1/gift-vouchers/{id}", { params: { id } }), staleTime: 0 });

/** Every change answers with the whole voucher, so the open dialog shows it at once. */
function useVoucherChange<T>(run: (input: T) => Promise<GiftVoucher>) {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: run,
    onSuccess: async (voucher) => {
      await qc.invalidateQueries({ queryKey: keys.giftVouchers.all });
      if (voucher.id) qc.setQueryData(keys.giftVouchers.one(voucher.id), voucher);
    },
  });
}

export const useSellVoucher = () => useVoucherChange((body: GiftVoucherSaleRequest) => api.post("/api/v1/gift-vouchers", { body }));

type Change = { id: string; version: number };
export const useRefundVoucher = () =>
  useVoucherChange(({ id, version, ...body }: Change & { tender: string; reference?: string; reason: string }) => api.post("/api/v1/gift-vouchers/{id}/refund", { params: { id }, body, ifMatch: version }));
export const useExtendVoucher = () =>
  useVoucherChange(({ id, version, ...body }: Change & { expiresOn: string; reason: string }) => api.put("/api/v1/gift-vouchers/{id}/expiry", { params: { id }, body, ifMatch: version }));
export const useCloseVoucher = () => useVoucherChange(({ id, version }: Change) => api.post("/api/v1/gift-vouchers/{id}/close", { params: { id }, ifMatch: version }));

/** The chosen customer's vouchers that can still pay here, for a reminder at the counter. */
export const useCustomerVouchers = (partyId: string, branchId: string | undefined, enabled: boolean) =>
  useQuery({
    queryKey: keys.giftVouchers.usable(partyId, branchId),
    queryFn: () => api.get("/api/v1/gift-vouchers/usable", { query: { partyId, branchId } }),
    enabled: enabled && Boolean(partyId),
    staleTime: 0,
  });

/** Asked by the counter; the code goes in the body so it stays out of addresses and logs. */
export const useCheckVoucher = () => useMutation({ mutationFn: (body: { code: string; branchId?: string }) => api.post("/api/v1/gift-vouchers/check", { body }) });
