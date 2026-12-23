import { Card, EmptyState, formatMoney } from "@meno/ui";
import { shareText, shareWidth, type WholesaleSalesmanRow } from "../wholesaleDashboard";
import { DashboardBarRow } from "./DashboardBarRow";

function rowLabel(row: WholesaleSalesmanRow): string {
  if (row.kind === "UNASSIGNED") return "No salesman assigned";
  if (row.kind === "OTHERS") return "Other salesmen";
  return row.name ?? "";
}

/**
 * Sales this month by salesman (DSH-03): the top five, the rest as one row and the customers with no salesman as another.
 * A bill counts for the salesman set up on its customer. Sales and share come from the server.
 */
export function WholesaleSalesmanCard({ rows }: { rows: WholesaleSalesmanRow[] }) {
  return (
    <Card className="flex flex-col gap-3" data-testid="wholesale-salesmen">
      <h2 className="text-[14px] font-medium text-ink">Salesman performance this month</h2>
      {rows.length === 0 ? (
        <EmptyState title="No wholesale sales this month." />
      ) : (
        <ul className="flex flex-col divide-y divide-line rounded-tile shadow-[inset_0_0_0_1px_var(--line)]" data-testid="salesmen-list">
          {rows.map((row) => (
            <DashboardBarRow key={`${row.kind}-${row.salesmanId ?? ""}`} label={rowLabel(row)} note={`${row.invoices === 1 ? "1 bill" : `${row.invoices} bills`} · ${shareText(row.sharePct)}`} value={formatMoney(row.total)} width={shareWidth(row.sharePct)} />
          ))}
        </ul>
      )}
      <p className="text-[12.5px] text-ink-3">A bill counts for the salesman set up on its customer. Figures are before returns.</p>
    </Card>
  );
}
