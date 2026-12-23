"use client";

import { useCallback, useState } from "react";
import type { LicenseInvoice } from "@meno/api-client";
import { Badge, Button, Callout, Card, EmptyState, PageHeader, Skeleton, formatDate, formatMoney } from "@meno/ui";
import { LicenseInvoiceDocument } from "@/features/platform/components/LicenseInvoiceDocument";
import { PrintOnly } from "@/features/platform/components/PrintOnly";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { useTenantBills } from "../billingQueries";

const STATUS: Record<string, { label: string; tint?: "green" | "red" }> = {
  PAID: { label: "Paid", tint: "green" },
  DUE: { label: "Due", tint: "red" },
  CREDITED: { label: "Reversed" },
  CREDIT_NOTE: { label: "Credit note" },
};

/** /admin/billing (ADM-10): MENO's invoices to this business and the payments received. */
export function BillingScreen() {
  const permissions = usePermissions();
  const bills = useTenantBills();
  const [printing, setPrinting] = useState<LicenseInvoice | null>(null);
  const printed = useCallback(() => setPrinting(null), []);

  if (!permissions.isPending && !permissions.has("subscription.billing.view")) return <Callout tone="critical">You don&rsquo;t have permission to see MENO&rsquo;s invoices.</Callout>;
  const items = bills.data?.items ?? [];
  return (
    <div className="flex flex-col gap-4">
      <PageHeader title="Billing & invoices" description="MENO's invoices to your business and your payment history." />
      {bills.isError && <Callout tone="critical">{problemMessage(bills.error, "Couldn't load your invoices.")}</Callout>}
      {bills.isPending && <Skeleton className="h-32" />}
      {bills.data && items.length === 0 && <EmptyState title="MENO has not invoiced your business yet." />}
      {items.map(({ invoice, due, status, payments }) => (
        <Card key={invoice?.id} className="flex flex-col gap-2 p-4" data-testid="bill-row">
          <div className="flex flex-wrap items-center gap-2">
            <span className="min-w-0 flex-1 basis-48 text-[13.5px] text-ink">{`${invoice?.number} · ${formatDate(invoice?.issuedOn ?? "")} · ${formatMoney(invoice?.total)}`}</span>
            <Badge tint={STATUS[status ?? ""]?.tint}>{STATUS[status ?? ""]?.label ?? status}</Badge>
            <Button variant="outline" size="sm" onClick={() => setPrinting(invoice ?? null)} aria-label={`Print ${invoice?.number}`}>
              Print / PDF
            </Button>
          </div>
          <p className="text-[12.5px] text-ink-3">{invoice?.description}</p>
          {status === "DUE" && <p className="text-[12.5px] text-ink">{`${formatMoney(due)} to pay`}</p>}
          {(payments ?? []).map((p) => (
            <p key={p.id} className="text-[12.5px] text-ink-3">{`Paid ${formatMoney(p.amount)} on ${formatDate(p.paidOn ?? "")} · ${p.reference}`}</p>
          ))}
        </Card>
      ))}
      {printing && (
        <PrintOnly onDone={printed}>
          <LicenseInvoiceDocument invoice={printing} />
        </PrintOnly>
      )}
    </div>
  );
}
