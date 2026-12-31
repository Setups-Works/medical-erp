"use client";

import { StatStrip, formatCount, formatMoney, isoDateInZone } from "@marunthagam/ui";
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
  return <StatStrip data-testid="pi-figures" stats={figures} />;
}
