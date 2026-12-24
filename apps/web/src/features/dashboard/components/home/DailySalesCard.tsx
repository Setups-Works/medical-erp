import type { HomeDay } from "@marunthagam/api-client";
import { formatMoney, formatWeekday } from "@marunthagam/ui";
import { BarChart, type ChartSeries } from "../BarChart";
import { ChartLegend } from "../ChartLegend";
import { DashCard } from "../DashCard";

/** Sales and purchases day by day for the last week, ending today. */
export function DailySalesCard({ days, className }: { days: HomeDay[]; className?: string }) {
  const purchases = days.some((d) => d.purchases != null);
  const series: ChartSeries[] = [{ label: "Sales", className: "bg-accent" }, ...(purchases ? [{ label: "Purchases", className: "bg-line-2" }] : [])];
  return (
    <DashCard title={`Sales, last ${days.length} days`} aside={<ChartLegend series={series} />} className={className} data-testid="home-daily-sales">
      <BarChart
        series={series}
        format={formatMoney}
        points={days.map((d, i) => ({ label: i === days.length - 1 ? "Today" : formatWeekday(d.date ?? ""), values: purchases ? [d.sales ?? "0", d.purchases ?? "0"] : [d.sales ?? "0"] }))}
      />
    </DashCard>
  );
}
