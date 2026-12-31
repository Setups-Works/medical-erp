"use client";

import { formatMoney } from "@marunthagam/ui";
import { useFinanceDashboard } from "../../queries";
import { SplitCard } from "../SplitCard";
import { DashCard } from "../DashCard";
import { CardState } from "./CardState";

export function PaymentModesCard({ className }: { className?: string }) {
  const finance = useFinanceDashboard();
  if (!finance.data) {
    return (
      <DashCard title="Payment modes" className={className}>
        <CardState query={finance} />
      </DashCard>
    );
  }
  const total = finance.data.tiles?.find((t) => t.key === "SALES_THIS_MONTH" && t.status === "READY")?.value;
  return (
    <SplitCard
      id="home-payment-modes"
      title="Payment modes"
      note="this month"
      total={total != null ? formatMoney(total) : undefined}
      className={className}
      emptyTitle="No sales this month."
      rows={(finance.data.salesByPaymentMode ?? []).map((m) => ({ key: m.paymentMode ?? "", label: m.paymentMode ?? "Not recorded", value: formatMoney(m.total), amount: m.total ?? "0" }))}
    />
  );
}
