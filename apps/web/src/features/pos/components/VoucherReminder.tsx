"use client";

import { formatDate, formatMoney } from "@marunthagam/ui";
import { useCustomerVouchers } from "@/features/giftVouchers/queries";

/** The customer holds a voucher (CRM-09). It never fills in the code: the customer shows it, so picking a name can't spend their money. */
export function VoucherReminder({ partyId, branchId }: { partyId: string; branchId: string | undefined }) {
  const { data } = useCustomerVouchers(partyId, branchId, true);
  if (!data?.length) return null;
  return (
    <div role="status" className="border-b border-line px-4 py-2.5 text-[12.5px] text-ink-3 2xl:px-5" data-testid="pos-voucher-reminder">
      {data.map((v, i) => (
        <p key={i} className="text-ink">
          Gift voucher …{v.last4} has <b className="font-medium tabular-nums">{formatMoney(v.balance)}</b> left, until {formatDate(v.expiresOn ?? "")}.
        </p>
      ))}
      <p>Ask for the code, then press F9 and choose Gift voucher.</p>
    </div>
  );
}
