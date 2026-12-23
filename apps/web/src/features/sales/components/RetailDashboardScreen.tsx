"use client";

import { isApiError } from "@meno/api-client";
import { Button, Callout, PageHeader, Skeleton } from "@meno/ui";
import { usePermissions } from "@/hooks/usePermissions";
import { useRetailDashboard } from "../queries";
import { SALES_INVOICE_PERMISSION, sortTiles, tileTitle, tileView } from "../utils";
import { KpiGrid } from "@/features/dashboard/components/KpiGrid";
import { KpiTile } from "@/features/dashboard/components/KpiTile";
import { PaymentModesCard } from "@/features/dashboard/components/home/PaymentModesCard";
import { RecentBillsCard } from "@/features/dashboard/components/home/RecentBillsCard";
import { SalesTrendChartCard } from "@/features/dashboard/components/home/SalesTrendChartCard";

const PERMISSION = "sales.dashboard.view";

/**
 * Retail dashboard (/dashboard/retail, DSH-02). Five headline tiles from GET /api/v1/dashboard/retail. There are no
 * sales invoice, collection or sales return tables yet, so every tile arrives "not available" with the server's reason: it is said plainly
 * and nothing is shown as 0. A real value, when one arrives, is printed exactly as the server sent it (no number maths).
 */
export function RetailDashboardScreen() {
  const permissions = usePermissions();
  const dashboard = useRetailDashboard();
  const denied = (!permissions.isPending && !permissions.isError && !permissions.has(PERMISSION)) || (dashboard.isError && isApiError(dashboard.error) && dashboard.error.status === 403);

  const header = <PageHeader eyebrow="Dashboard" title="Retail dashboard" description="Counter sales, bills today, collections by mode, returns and top items at a glance." className="mb-0" />;

  if (denied) {
    return (
      <div className="flex flex-col gap-4">
        {header}
        <Callout tone="warning">You don&rsquo;t have permission to see the retail dashboard. Ask the business owner if you need it.</Callout>
      </div>
    );
  }
  if (dashboard.isError) {
    return (
      <div className="flex flex-col gap-4">
        {header}
        <Callout
          tone="critical"
          action={
            <Button variant="outline" size="sm" onClick={() => void dashboard.refetch()} data-testid="retail-retry">
              Try again
            </Button>
          }
        >
          Couldn&rsquo;t load the retail dashboard.
        </Callout>
      </div>
    );
  }
  if (dashboard.isPending) {
    return (
      <div className="flex flex-col gap-4" aria-busy="true" aria-label="Loading" data-testid="retail-loading">
        {header}
        <div className="grid gap-4 sm:grid-cols-2 xl:grid-cols-5">
          {Array.from({ length: 5 }, (_, i) => (
            <Skeleton key={i} className="h-28" />
          ))}
        </div>
      </div>
    );
  }

  const tiles = sortTiles(dashboard.data.tiles ?? []);
  return (
    <div className="flex flex-col gap-4" data-testid="retail-dashboard">
      {header}
      {tiles.some((t) => tileView(t).kind !== "value") && <Callout tone="info">Some figures appear here once counter billing, payment modes and sales returns are built.</Callout>}
      <div data-testid="retail-tiles">
        <KpiGrid>
          {tiles.map((tile) => {
            const view = tileView(tile);
            return <KpiTile key={tile.key ?? tileTitle(tile.key)} id={tile.key ?? "unknown"} title={tileTitle(tile.key)} value={view.kind === "value" ? view.value : null} reason={view.kind === "value" ? undefined : view.reason} />;
          })}
        </KpiGrid>
      </div>
      <div className="grid gap-4 lg:grid-cols-12">
        {permissions.has("reporting.salesregister.view") && <SalesTrendChartCard className="lg:col-span-8" />}
        {permissions.has("finance.reports.view") && <PaymentModesCard className="lg:col-span-4" />}
        {permissions.has(SALES_INVOICE_PERMISSION) && <RecentBillsCard className="lg:col-span-12" />}
      </div>
    </div>
  );
}
