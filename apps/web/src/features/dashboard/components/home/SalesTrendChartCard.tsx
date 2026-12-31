"use client";

import { EmptyState, formatMoney } from "@marunthagam/ui";
import { useSalesTrend } from "@/features/reports/salesRegisterQueries";
import { BarChart, type ChartSeries } from "../BarChart";
import { ChartLegend } from "../ChartLegend";
import { DashCard } from "../DashCard";
import { CardState } from "./CardState";

const SERIES: ChartSeries[] = [
  { label: "Sales", className: "bg-accent" },
  { label: "Purchases", className: "bg-line-2" },
];
const MONTHS = 6;

export function SalesTrendChartCard({ className }: { className?: string }) {
  const trend = useSalesTrend(true);
  const rows = (trend.data?.months ?? []).slice(-MONTHS);
  return (
    <DashCard title={`Sales, last ${MONTHS} months`} aside={<ChartLegend series={SERIES} />} className={className}>
      {!trend.data ? (
        <CardState query={trend} />
      ) : rows.length === 0 ? (
        <EmptyState title="No sales yet." />
      ) : (
        <BarChart series={SERIES} format={formatMoney} points={rows.map((r) => ({ label: r.month ?? "", values: [r.sales ?? "0", r.purchases ?? "0"] }))} />
      )}
    </DashCard>
  );
}
