"use client";

import { isApiError } from "@marunthagam/api-client";
import { Callout, PageHeader, formatDate, formatMoney } from "@marunthagam/ui";
import { usePermissions } from "@/hooks/usePermissions";
import { useFinanceDashboard } from "../queries";
import { DashboardError } from "./DashboardError";
import { DashboardSkeleton } from "./DashboardSkeleton";
import { KpiGrid } from "./KpiGrid";
import { KpiTile } from "./KpiTile";
import { SplitCard } from "./SplitCard";
import { SalesTrendChartCard } from "./home/SalesTrendChartCard";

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
  EXPENSES: "Expenses this month",
  GST_LIABILITY: "GST payable",
};

/** Where each figure comes from, one click away (ACX-13). Routes only; the pages apply their own permissions. */
const DRILL_DOWN: Record<string, string> = {
  SALES_THIS_MONTH: "/sales/invoices/",
  PURCHASES_THIS_MONTH: "/purchase/invoices/",
  GST_ON_SALES: "/sales/invoices/",
  GST_ON_PURCHASES: "/purchase/invoices/",
  OPENING_DUE_TO_YOU: "/finance/ledgers/customers/",
  OPENING_YOU_OWE: "/finance/ledgers/suppliers/",
  CASH: "/finance/ledger/?code=CASH",
  BANK: "/finance/ledger/?code=BANK_DEFAULT",
  RECEIVABLES: "/finance/ledgers/customers/",
  PAYABLES: "/finance/ledgers/suppliers/",
  EXPENSES: "/finance/expenses/",
  GST_LIABILITY: "/finance/trial-balance/",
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
        <DashboardError message="Couldn’t load the financial dashboard." onRetry={() => void dashboard.refetch()} />
      </div>
    );
  }
  if (dashboard.isPending) {
    return (
      <div className="flex flex-col gap-4" aria-busy="true" aria-label="Loading">
        {header}
        <DashboardSkeleton tiles={12} />
      </div>
    );
  }

  const { from, to } = dashboard.data;
  const modes = dashboard.data.salesByPaymentMode ?? [];
  return (
    <div className="flex flex-col gap-4" data-testid="finance-dashboard">
      {header}
      <Callout tone="info">
        {from && to ? `${formatDate(from)} to ${formatDate(to)}. ` : ""}Figures are from saved bills, before returns. Cash and bank are as the books stand. Payables are what you owe suppliers. GST payable is an estimate for this month after input credit. Receivables are what customers owe you after receipts.
      </Callout>
      <KpiGrid>
        {(dashboard.data.tiles ?? []).map((tile) => (
          <KpiTile key={tile.key} id={tile.key ?? ""} title={TITLES[tile.key ?? ""] ?? tile.key ?? ""} value={tile.status === "READY" && tile.value != null ? formatMoney(tile.value) : null} reason={tile.reason} href={DRILL_DOWN[tile.key ?? ""]} />
        ))}
      </KpiGrid>
      <div className="grid gap-4 lg:grid-cols-12">
      {permissions.has("reporting.salesregister.view") && <SalesTrendChartCard className="lg:col-span-8" />}
      <SplitCard
        className="lg:col-span-4"
        id="payment-modes"
        title="Sales this month by payment mode"
        emptyTitle="No sales this month."
        rows={modes.map((m) => ({ key: m.paymentMode ?? "", label: m.paymentMode ?? "Not recorded", note: m.invoices === 1 ? "1 bill" : `${m.invoices} bills`, value: formatMoney(m.total), amount: m.total ?? "0" }))}
      />
      </div>
    </div>
  );
}
