"use client";

import { isApiError, type FinanceTile } from "@meno/api-client";
import { Button, Callout, Card, EmptyState, PageHeader, Skeleton, formatDate, formatMoney } from "@meno/ui";
import { usePermissions } from "@/hooks/usePermissions";
import { useFinanceDashboard } from "../queries";

const PERMISSION = "finance.reports.view";

const TITLES: Record<string, string> = {
  SALES_THIS_MONTH: "Sales this month",
  PURCHASES_THIS_MONTH: "Purchases this month",
  GST_ON_SALES: "GST on sales bills",
  GST_ON_PURCHASES: "GST on purchase bills",
  OPENING_DUE_TO_YOU: "Opening balances due to you",
  OPENING_YOU_OWE: "Opening balances you owe",
  CASH: "Cash in hand",
  BANK: "Bank balance",
  RECEIVABLES: "Receivables",
  PAYABLES: "Payables",
  EXPENSES: "Expenses",
  GST_LIABILITY: "GST payable",
};

/**
 * Financial dashboard (/dashboard/finance, DSH-05). Tiles from GET /api/v1/dashboard/finance; a tile without data says
 * so with the server's reason. Money is formatted from the server's decimal strings and never added up here.
 */
export function FinanceDashboardScreen() {
  const permissions = usePermissions();
  const dashboard = useFinanceDashboard();
  const denied = (!permissions.isPending && !permissions.isError && !permissions.has(PERMISSION)) || (dashboard.isError && isApiError(dashboard.error) && dashboard.error.status === 403);
  const header = <PageHeader eyebrow="Dashboard" title="Financial dashboard" description="Sales, purchases and balances for this month." className="mb-0" />;

  if (denied) {
    return (
      <div className="flex flex-col gap-4">
        {header}
        <Callout tone="warning">You don&rsquo;t have permission to see the financial dashboard. Ask the business owner if you need it.</Callout>
      </div>
    );
  }
  if (dashboard.isError) {
    return (
      <div className="flex flex-col gap-4">
        {header}
        <Callout tone="critical" action={<Button variant="outline" size="sm" onClick={() => void dashboard.refetch()}>Try again</Button>}>
          Couldn&rsquo;t load the financial dashboard.
        </Callout>
      </div>
    );
  }
  if (dashboard.isPending) {
    return (
      <div className="flex flex-col gap-4" aria-busy="true" aria-label="Loading">
        {header}
        <div className="grid gap-4 sm:grid-cols-2 xl:grid-cols-4">
          {Array.from({ length: 12 }, (_, i) => (
            <Skeleton key={i} className="h-28" />
          ))}
        </div>
      </div>
    );
  }

  const { from, to } = dashboard.data;
  const modes = dashboard.data.salesByPaymentMode ?? [];
  return (
    <div className="flex flex-col gap-6" data-testid="finance-dashboard">
      {header}
      <Callout tone="info">
        {from && to ? `${formatDate(from)} to ${formatDate(to)}. ` : ""}Figures are from saved bills, before returns. Receipts, payments and expenses aren&rsquo;t built yet, so cash, bank and current dues are not available.
      </Callout>
      <ul className="grid gap-4 sm:grid-cols-2 xl:grid-cols-4">
        {(dashboard.data.tiles ?? []).map((tile) => (
          <li key={tile.key} className="min-w-0">
            <Tile tile={tile} />
          </li>
        ))}
      </ul>
      <section className="flex flex-col gap-3" aria-labelledby="payment-modes-title">
        <h2 id="payment-modes-title" className="text-[14px] font-medium text-ink">
          Sales this month by payment mode
        </h2>
        {modes.length === 0 ? (
          <EmptyState title="No sales this month." />
        ) : (
          <ul className="flex flex-col divide-y divide-line rounded-card shadow-[inset_0_0_0_1px_var(--line)]" data-testid="payment-modes">
            {modes.map((m) => (
              <li key={m.paymentMode ?? ""} className="flex flex-wrap items-baseline gap-x-4 gap-y-1 px-4 py-3">
                <span className="min-w-0 flex-1 truncate text-ink">{m.paymentMode ?? "Not recorded"}</span>
                <span className="text-[12.5px] text-ink-3">{m.invoices === 1 ? "1 bill" : `${m.invoices} bills`}</span>
                <span className="font-mono tabular-nums text-ink">{formatMoney(m.total)}</span>
              </li>
            ))}
          </ul>
        )}
      </section>
    </div>
  );
}

function Tile({ tile }: { tile: FinanceTile }) {
  const key = tile.key ?? "";
  const ready = tile.status === "READY" && tile.value != null;
  return (
    <Card className="flex h-full flex-col gap-2" data-testid={`tile-${key}`}>
      <h2 className="text-[13px] font-medium text-ink-3">{TITLES[key] ?? key}</h2>
      {ready ? (
        <p className="break-words text-[24px] font-medium tabular-nums text-ink" data-testid="tile-value">
          {formatMoney(tile.value)}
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
