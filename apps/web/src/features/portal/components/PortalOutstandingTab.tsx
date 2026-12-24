"use client";

import { Badge, Button, Callout, Card, DataTable, formatDate, formatMoney } from "@marunthagam/ui";
import { problemMessage } from "@/lib/problem";
import { usePortalOutstanding, useSessionEnd } from "../queries";

/** What the shop owes the distributor now, and which invoices are open. */
export function PortalOutstandingTab() {
  const dues = usePortalOutstanding();
  useSessionEnd(dues.error);
  if (dues.isError)
    return (
      <Callout
        tone="critical"
        action={
          <Button variant="outline" size="sm" onClick={() => void dues.refetch()}>
            Try again
          </Button>
        }
      >
        {problemMessage(dues.error, "Couldn't load what you owe.")}
      </Callout>
    );
  const figures = [
    { label: "You owe", value: dues.data?.outstanding },
    { label: "Overdue", value: dues.data?.overdue },
  ];
  return (
    <div className="flex flex-col gap-4" data-testid="portal-outstanding">
      <div className="grid grid-cols-2 gap-3 sm:max-w-md">
        {figures.map((f) => (
          <Card key={f.label} className="p-4">
            <p className="text-[12.5px] text-ink-3">{f.label}</p>
            <p className="mt-1 font-mono text-[18px] tabular-nums text-ink">{f.value ? formatMoney(f.value) : "…"}</p>
          </Card>
        ))}
      </div>
      <DataTable
        label="Open invoices"
        rows={dues.data?.bills ?? []}
        getKey={(b) => b.invoiceNo ?? ""}
        loading={dues.isPending}
        emptyTitle="No open invoices."
        columns={[
          { key: "no", header: "Invoice", cell: (b) => <span className="font-mono">{b.invoiceNo}</span> },
          { key: "date", header: "Date", cell: (b) => (b.invoiceDate ? formatDate(b.invoiceDate) : "") },
          {
            key: "due",
            header: "Due",
            cell: (b) => (
              <span className="flex flex-wrap items-center gap-2">
                {b.dueDate ? formatDate(b.dueDate) : ""}
                {b.overdue && <Badge tint="red">Overdue</Badge>}
              </span>
            ),
          },
          { key: "open", header: "Still to pay", numeric: true, cell: (b) => (b.open ? formatMoney(b.open) : "") },
        ]}
      />
    </div>
  );
}
