import type { HomePaymentMode } from "@marunthagam/api-client";
import { formatMoney } from "@marunthagam/ui";
import { SplitCard } from "../SplitCard";

/** How the period's bills were paid. */
export function PeriodModesCard({ modes, total, note, className }: { modes: HomePaymentMode[]; total: string; note: string; className?: string }) {
  return (
    <SplitCard
      id="home-payment-modes"
      title="Payment modes"
      note={note}
      total={formatMoney(total)}
      className={className}
      emptyTitle="No sales in this period."
      rows={modes.map((m) => ({ key: m.paymentMode ?? "", label: m.paymentMode ?? "Not recorded", value: formatMoney(m.total), amount: m.total ?? "0" }))}
    />
  );
}
