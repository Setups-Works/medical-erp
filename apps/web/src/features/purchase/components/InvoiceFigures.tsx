"use client";

import { Skeleton, formatCount, formatMoney, isoDateInZone } from "@meno/ui";
import { usePurchaseHistory } from "@/features/reports/queries";
import { usePermissions } from "@/hooks/usePermissions";
import { useInvoices } from "../queries";

/**
 * This month's posted bills (the purchase report's totals, by supplier invoice date) and the drafts still to post, above
 * the list. The report figures need reporting.purchase.view; without it only the drafts show. A failed load hides the figure.
 */
export function InvoiceFigures({ enabled }: { enabled: boolean }) {
  const permissions = usePermissions();
  const today = isoDateInZone("Asia/Kolkata");
  const canReport = enabled && permissions.has("reporting.purchase.view");
  const month = usePurchaseHistory({ status: "POSTED", from: `${today.slice(0, 8)}01`, to: today }, 0, canReport);
  const drafts = useInvoices({ status: "DRAFT" }, 0, enabled);
  const t = month.data?.totals;

  const figures = [
    ...(canReport && !month.isError
      ? [
          { label: "Bills this month", value: t && formatCount(t.invoiceCount ?? 0), hint: "posted, by bill date" },
          { label: "Purchase value", value: t && formatMoney(t.grandTotal), hint: "including GST" },
          { label: "GST on bills", value: t && formatMoney(t.tax), hint: "this month" },
        ]
      : []),
    ...(enabled && !drafts.isError ? [{ label: "Drafts", value: drafts.data && formatCount(drafts.data.totalItems ?? 0), hint: "not in stock yet" }] : []),
  ];
  if (figures.length === 0) return null;

  return (
    <dl className="flex flex-wrap gap-px overflow-hidden rounded-card border border-line bg-line" data-testid="pi-figures">
      {figures.map((f) => (
        <div key={f.label} className="flex min-w-[calc(50%-1px)] flex-1 flex-col gap-1.5 bg-raised px-4 py-3.5 sm:px-5 lg:min-w-0">
          <dt className="text-[12.5px] text-ink-3">{f.label}</dt>
          <dd className="font-display text-[22px] leading-none font-semibold tracking-[-0.022em] tabular-nums text-ink">{f.value ?? <Skeleton className="h-[22px] w-20" />}</dd>
          <dd className="text-[12px] text-ink-3">{f.hint}</dd>
        </div>
      ))}
    </dl>
  );
}
