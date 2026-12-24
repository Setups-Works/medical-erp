import type { HomeKpi } from "@marunthagam/api-client";
import { kpiView } from "../../overview";
import { KpiGrid } from "../KpiGrid";
import { KpiTile } from "../KpiTile";
import { StatusText } from "../StatusText";

/** The period's headline figures in one strip, each with its change against the period before. */
export function OverviewStrip({ kpis, versus, label }: { kpis: HomeKpi[]; versus: string; label: string }) {
  return (
    <section aria-label={label} data-testid="home-headline">
      <KpiGrid>
        {kpis.map((k) => {
          const v = kpiView(k, versus);
          return <KpiTile key={v.id} id={v.id} title={v.title} value={v.value} reason="No bill with a known stock cost in this period." href={v.href} footer={v.change && <p className="mt-1"><StatusText tone={v.change.tone}>{v.change.text}</StatusText></p>} />;
        })}
      </KpiGrid>
    </section>
  );
}
