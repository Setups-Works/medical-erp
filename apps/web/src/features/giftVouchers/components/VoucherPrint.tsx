"use client";

import type { GiftVoucher } from "@marunthagam/api-client";
import { formatDate, formatMoney } from "@marunthagam/ui";
import { PrintOnly } from "@/features/platform/components/PrintOnly";
import { InvoiceQr } from "@/features/sales/components/InvoiceQr";

/** The slip for the customer. The terms are the rules the API enforces, printed so nothing is a surprise later. */
export function VoucherPrint({ voucher: v, onDone }: { voucher: GiftVoucher; onDone: () => void }) {
  return (
    <PrintOnly onDone={onDone}>
      <div className="flex max-w-[90mm] flex-col gap-3 text-[12px]">
        <p className="text-[16px] font-semibold">Gift voucher</p>
        <p className="text-[24px] font-semibold tabular-nums">{formatMoney(v.balance)}</p>
        {v.recipient && <p>For {v.recipient}</p>}
        <InvoiceQr value={v.code ?? ""} size={120} label="Voucher code as a QR code" />
        <p className="font-mono text-[16px]">{v.code}</p>
        <p>Use it by {formatDate(v.expiresOn ?? "")}.</p>
        <ul className="list-disc pl-4">
          <li>Sold at {v.branchName}. Use it at any shop of the same company, on one bill or several.</li>
          <li>Whoever has the code can use it, so keep it safe.</li>
          <li>Once part of it is used, the rest is not paid out in cash.</li>
          <li>GST is included in the bills it pays, not in this voucher.</li>
        </ul>
      </div>
    </PrintOnly>
  );
}
