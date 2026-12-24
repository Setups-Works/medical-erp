"use client";

import { isApiError } from "@marunthagam/api-client";
import { Callout, PageHeader, formatMoney } from "@marunthagam/ui";
import { DashboardError } from "@/features/dashboard/components/DashboardError";
import { DashboardSkeleton } from "@/features/dashboard/components/DashboardSkeleton";
import { KpiGrid } from "@/features/dashboard/components/KpiGrid";
import { KpiTile } from "@/features/dashboard/components/KpiTile";
import { TopList } from "@/features/dashboard/components/TopList";
import { usePermissions } from "@/hooks/usePermissions";
import { useWholesaleDashboard } from "../queries";
import { WholesaleCountsCard } from "./WholesaleCountsCard";
import { WholesaleCreditBreachesCard } from "./WholesaleCreditBreachesCard";
import { WholesaleReceivablesCard } from "./WholesaleReceivablesCard";
import { WholesaleSalesmanCard } from "./WholesaleSalesmanCard";

const PERMISSION = "sales.wholesale.view";

const TITLES: Record<string, string> = {
  SALES_TODAY: "Sales today",
  BILLS_TODAY: "Bills today",
  SALES_THIS_MONTH: "Sales this month",
  ORDERS_BY_STATUS: "Orders by status",
  DISPATCH: "Dispatch today",
  RECEIVABLES: "Receivables",
  CREDIT_LIMIT_BREACHES: "Over credit limit",
  SALESMAN_PERFORMANCE: "Salesmen with sales this month",
};
const MONEY = new Set(["SALES_TODAY", "SALES_THIS_MONTH", "RECEIVABLES"]);

/**
 * Wholesale dashboard (/dashboard/wholesale, DSH-03). Everything comes from GET /api/v1/dashboard/wholesale. A tile
 * without data says so with the server's reason (dispatch until its pages exist); receivables and credit
 * breaches are only shown when the server says the viewer may see them. Money is formatted from the server's decimal
 * strings and never added up here.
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

  const data = dashboard.data;
  const customers = data.topCustomers ?? [];
  const orderStatuses = data.orderStatuses ?? [];
  const dispatchStages = data.dispatchStages ?? [];
  return (
    <div className="flex flex-col gap-4" data-testid="wholesale-dashboard">
      {header}
      <Callout tone="info">Sales are from saved wholesale bills, before returns. Receivables are what customers owe after receipts and credit notes. Dispatch shows &ldquo;not available&rdquo; until the Challans and Dispatch pages are built.</Callout>
      <KpiGrid>
        {(data.tiles ?? []).map((tile) => (
          <KpiTile key={tile.key} id={tile.key ?? ""} title={TITLES[tile.key ?? ""] ?? tile.key ?? ""} value={tile.status === "READY" && tile.value != null ? (MONEY.has(tile.key ?? "") ? formatMoney(tile.value) : tile.value) : null} reason={tile.reason} />
        ))}
      </KpiGrid>
      <div className="grid gap-4 lg:grid-cols-2">
        {data.showReceivables && data.receivables && <WholesaleReceivablesCard receivables={data.receivables} />}
        {data.showCreditBreaches && data.creditBreaches && <WholesaleCreditBreachesCard breaches={data.creditBreaches} />}
        <WholesaleSalesmanCard rows={data.salesmen ?? []} />
        {orderStatuses.length > 0 && <WholesaleCountsCard id="wholesale-orders" title="Orders by status" counts={orderStatuses} />}
        {dispatchStages.length > 0 && <WholesaleCountsCard id="wholesale-dispatch" title="Dispatch today" counts={dispatchStages} />}
      </div>
      <TopList
        id="top-customers"
        title="Top customers this month"
        emptyTitle="No wholesale sales this month."
        rows={customers.map((c) => ({ key: `${c.partyId ?? ""}-${c.name}`, label: c.name ?? "", note: c.invoices === 1 ? "1 bill" : `${c.invoices} bills`, value: formatMoney(c.total), amount: c.total }))}
      />
    </div>
  );
}
