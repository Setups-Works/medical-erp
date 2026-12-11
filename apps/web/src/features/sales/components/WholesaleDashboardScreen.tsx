"use client";

import { isApiError, type WholesaleTile } from "@meno/api-client";
import { Button, Callout, Card, EmptyState, PageHeader, Skeleton, formatMoney } from "@meno/ui";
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
        <Callout tone="critical" action={<Button variant="outline" size="sm" onClick={() => void dashboard.refetch()}>Try again</Button>}>
          Couldn&rsquo;t load the wholesale dashboard.
        </Callout>
      </div>
    );
  }
  if (dashboard.isPending) {
    return (
      <div className="flex flex-col gap-4" aria-busy="true" aria-label="Loading">
        {header}
        <div className="grid gap-4 sm:grid-cols-2 xl:grid-cols-4">
          {Array.from({ length: 8 }, (_, i) => (
            <Skeleton key={i} className="h-28" />
          ))}
        </div>
      </div>
    );
  }

  const customers = dashboard.data.topCustomers ?? [];
  return (
    <div className="flex flex-col gap-6" data-testid="wholesale-dashboard">
      {header}
      <Callout tone="info">Wholesale billing, orders and payments aren&rsquo;t built yet, so figures stay at zero or &ldquo;not available&rdquo; until they are.</Callout>
      <ul className="grid gap-4 sm:grid-cols-2 xl:grid-cols-4">
        {(dashboard.data.tiles ?? []).map((tile) => (
          <li key={tile.key} className="min-w-0">
            <Tile tile={tile} />
          </li>
        ))}
      </ul>
      <section className="flex flex-col gap-3" aria-labelledby="top-customers-title">
        <h2 id="top-customers-title" className="text-[14px] font-medium text-ink">
          Top customers this month
        </h2>
        {customers.length === 0 ? (
          <EmptyState title="No wholesale sales this month." />
        ) : (
          <ul className="flex flex-col divide-y divide-line rounded-card shadow-[inset_0_0_0_1px_var(--line)]" data-testid="top-customers">
            {customers.map((c) => (
              <li key={`${c.partyId ?? ""}-${c.name}`} className="flex flex-wrap items-baseline gap-x-4 gap-y-1 px-4 py-3">
                <span className="min-w-0 flex-1 truncate text-ink">{c.name}</span>
                <span className="text-[12.5px] text-ink-3">{c.invoices === 1 ? "1 bill" : `${c.invoices} bills`}</span>
                <span className="font-mono tabular-nums text-ink">{formatMoney(c.total)}</span>
              </li>
            ))}
          </ul>
        )}
      </section>
    </div>
  );
}

function Tile({ tile }: { tile: WholesaleTile }) {
  const key = tile.key ?? "";
  const ready = tile.status === "READY" && tile.value != null;
  return (
    <Card className="flex h-full flex-col gap-2" data-testid={`tile-${key}`}>
      <h2 className="text-[13px] font-medium text-ink-3">{TITLES[key] ?? key}</h2>
      {ready ? (
        <p className="break-words text-[24px] font-medium tabular-nums text-ink" data-testid="tile-value">
          {MONEY.has(key) ? formatMoney(tile.value) : tile.value}
        </p>
      ) : (
        <>
          <p className="text-[15px] text-ink-3">Not available yet</p>
          {tile.reason && <p className="text-[12.5px] text-ink-3">{tile.reason}</p>}
        </>
      )}
    </Card>
  );
}
