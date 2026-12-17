"use client";

import { isApiError } from "@meno/api-client";
import { Callout, PageHeader, formatMoney } from "@meno/ui";
import { DashboardError } from "@/features/dashboard/components/DashboardError";
import { DashboardSkeleton } from "@/features/dashboard/components/DashboardSkeleton";
import { KpiGrid } from "@/features/dashboard/components/KpiGrid";
import { KpiTile } from "@/features/dashboard/components/KpiTile";
import { TopList } from "@/features/dashboard/components/TopList";
import { usePermissions } from "@/hooks/usePermissions";
import { useWholesaleDashboard } from "../queries";

const PERMISSION = "sales.wholesale.view";

const TITLES: Record<string, string> = {
  SALES_TODAY: "Sales today",
  BILLS_TODAY: "Bills today",
  SALES_THIS_MONTH: "Sales this month",
  ORDERS_BY_STATUS: "Orders by status",
  DISPATCH: "Dispatch today",
  RECEIVABLES: "Receivables",
  CREDIT_LIMIT_BREACHES: "Over credit limit",
  SALESMAN_PERFORMANCE: "Salesman performance",
};
const MONEY = new Set(["SALES_TODAY", "SALES_THIS_MONTH"]);

/**
 * Wholesale dashboard (/dashboard/wholesale, DSH-03). Tiles and top customers from GET /api/v1/dashboard/wholesale. A
 * tile without data says so with the server's reason; money is formatted from the server's decimal string.
 */
export function WholesaleDashboardScreen() {
  const permissions = usePermissions();
  const dashboard = useWholesaleDashboard();
  const denied = (!permissions.isPending && !permissions.isError && !permissions.has(PERMISSION)) || (dashboard.isError && isApiError(dashboard.error) && dashboard.error.status === 403);
  const header = <PageHeader eyebrow="Dashboard" title="Wholesale dashboard" description="Distributor sales, orders and receivables at a glance." className="mb-0" />;

  if (denied) {
    return (
      <div className="flex flex-col gap-4">
        {header}
        <Callout tone="warning">You don&rsquo;t have permission to see the wholesale dashboard. Ask the business owner if you need it.</Callout>
      </div>
    );
  }
  if (dashboard.isError) {
    return (
      <div className="flex flex-col gap-4">
        {header}
        <DashboardError message="Couldn’t load the wholesale dashboard." onRetry={() => void dashboard.refetch()} />
      </div>
    );
  }
  if (dashboard.isPending) {
    return (
      <div className="flex flex-col gap-4" aria-busy="true" aria-label="Loading">
        {header}
        <DashboardSkeleton tiles={8} />
      </div>
    );
  }

  const customers = dashboard.data.topCustomers ?? [];
  return (
    <div className="flex flex-col gap-6" data-testid="wholesale-dashboard">
      {header}
      <Callout tone="info">Wholesale billing, orders and payments aren&rsquo;t built yet, so figures stay at zero or &ldquo;not available&rdquo; until they are.</Callout>
      <KpiGrid>
        {(dashboard.data.tiles ?? []).map((tile) => (
          <KpiTile key={tile.key} id={tile.key ?? ""} title={TITLES[tile.key ?? ""] ?? tile.key ?? ""} value={tile.status === "READY" && tile.value != null ? (MONEY.has(tile.key ?? "") ? formatMoney(tile.value) : tile.value) : null} reason={tile.reason} />
        ))}
      </KpiGrid>
      <TopList
        id="top-customers"
        title="Top customers this month"
        emptyTitle="No wholesale sales this month."
        rows={customers.map((c) => ({ key: `${c.partyId ?? ""}-${c.name}`, label: c.name ?? "", note: c.invoices === 1 ? "1 bill" : `${c.invoices} bills`, value: formatMoney(c.total) }))}
      />
    </div>
  );
}
