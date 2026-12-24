"use client";

import Link from "next/link";
import { EmptyState, formatDate, formatMoney, zonedParts } from "@marunthagam/ui";
import { useActiveBranch } from "@/features/branches/useActiveBranch";
import { useSalesInvoices } from "@/features/sales/queries";
import { salesInvoiceStatus } from "@/features/sales/utils";
import { DashCard } from "../DashCard";
import { MiniTable } from "../MiniTable";
import { StatusText } from "../StatusText";
import { CardState } from "./CardState";

const ZONE = "Asia/Kolkata";

export function RecentBillsCard({ className }: { className?: string }) {
  const { branch } = useActiveBranch();
  const invoices = useSalesInvoices({ branchId: branch?.id }, 0);
  const rows = (invoices.data?.items ?? []).slice(0, 6);
  return (
    <DashCard title="Recent bills" note={branch?.name} href="/sales/invoices/" linkLabel="All invoices" className={className}>
      {!invoices.data ? (
        <CardState query={invoices} />
      ) : rows.length === 0 ? (
        <EmptyState title="No bills yet." />
      ) : (
        <MiniTable
          label="Recent bills"
          rows={rows}
          getKey={(r) => r.id ?? ""}
          columns={[
            {
              key: "no",
              header: "Bill no.",
              cell: (r) => (
                <Link href={`/sales/invoices/detail/?id=${r.id}`} className="font-mono text-[12.5px] underline-offset-2 hover:underline">
                  {r.docNo ?? "Draft"}
                </Link>
              ),
            },
            { key: "when", header: "Date", cell: (r) => `${formatDate(r.docDate)}${r.postedAt ? `, ${zonedParts(r.postedAt, ZONE).time}` : ""}` },
            { key: "who", header: "Customer", cell: (r) => <span className="block max-w-[180px] truncate">{r.customerName ?? "Walk-in"}</span> },
            { key: "net", header: "Amount", right: true, className: "text-ink", cell: (r) => formatMoney(r.net) },
            { key: "status", header: "Status", right: true, cell: (r) => <StatusText tone={r.status === "POSTED" ? "ok" : r.status === "DRAFT" ? "muted" : "warn"}>{salesInvoiceStatus(r.status ?? "").label}</StatusText> },
          ]}
        />
      )}
    </DashCard>
  );
}
