"use client";

import { useState } from "react";
import { toast } from "sonner";
import type { AdvanceTaxPayment, IncomeTaxOverview } from "@marunthagam/api-client";
import { Badge, Button, Callout, ConfirmDialog, DataTable, PageHeader, Select, formatDate, formatMoney } from "@marunthagam/ui";
import { DashboardSkeleton } from "@/features/dashboard/components/DashboardSkeleton";
import { KpiGrid } from "@/features/dashboard/components/KpiGrid";
import { KpiTile } from "@/features/dashboard/components/KpiTile";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { useIncomeTax, useRemoveTaxPayment } from "../queries";
import { change, instalmentStatus, nextToPay, taxYearLabel, taxYears } from "../utils";
import { EstimateDialog } from "./EstimateDialog";
import { PaymentDialog } from "./PaymentDialog";

const header = { eyebrow: "Dashboard", title: "Income-tax overview", description: "Turnover, profit and advance tax for the tax year." };

/**
 * /dashboard/income-tax (ACX-10): turnover and profit of the books in a tax year, and how much of the owner's own tax estimate is
 * due by each advance-tax date. Marunthagam never works out the income tax. Needs accounting.incometax.view; changes need .manage.
 */
export function IncomeTaxScreen() {
  const permissions = usePermissions();
  const allowed = permissions.has("accounting.incometax.view");
  const [pan, setPan] = useState<string>();
  const [year, setYear] = useState<number>();
  const q = useIncomeTax(pan, year, allowed);
  const t = q.data;
  if (!permissions.isPending && !permissions.isError && !allowed)
    return (
      <div className="flex flex-col gap-4">
        <PageHeader {...header} />
        <Callout tone="warning">You don&rsquo;t have permission to see the income-tax overview. Ask the business owner if you need it.</Callout>
      </div>
    );
  return (
    <div className="flex flex-col gap-4" data-testid="income-tax">
      <PageHeader
        {...header}
        actions={
          t && (
            <div className="flex flex-wrap gap-2">
              {(t.taxpayers?.length ?? 0) > 1 && <Select aria-label="Taxpayer" value={t.pan} onValueChange={setPan} options={(t.taxpayers ?? []).map((p) => ({ value: p.pan ?? "", label: `${p.names} (${p.pan})` }))} />}
              <Select aria-label="Tax year" value={String(t.taxYear)} onValueChange={(v) => setYear(Number(v))} options={taxYears(t.firstTaxYear ?? 0, t.currentTaxYear ?? 0).map((y) => ({ value: String(y), label: `Tax year ${taxYearLabel(y)}` }))} />
            </div>
          )
        }
      />
      {q.isError ? (
        <Callout
          tone="critical"
          action={
            <Button variant="outline" size="sm" onClick={() => void q.refetch()}>
              Try again
            </Button>
          }
        >
          {problemMessage(q.error, "Couldn't load the income-tax overview.")}
        </Callout>
      ) : !t ? (
        <DashboardSkeleton tiles={4} />
      ) : (
        <Overview key={`${t.pan}-${t.taxYear}`} t={t} />
      )}
    </div>
  );
}

function Overview({ t }: { t: IncomeTaxOverview }) {
  const [dialog, setDialog] = useState<"estimate" | "payment" | null>(null);
  const [removing, setRemoving] = useState<AdvanceTaxPayment | null>(null);
  const remove = useRemoveTaxPayment();
  const next = nextToPay(t.instalments ?? []);
  const manage = t.canManage && Boolean(t.pan);
  return (
    <>
      <KpiGrid>
        <KpiTile id="TURNOVER" title="Turnover before GST" value={formatMoney(t.books?.turnover)} note={change(t.books?.turnover, t.yearBefore?.turnover) ?? undefined} href="/reports/financial/" />
        <KpiTile id="PROFIT" title="Profit in the books" value={formatMoney(t.books?.profit)} note={change(t.books?.profit, t.yearBefore?.profit) ?? undefined} href="/reports/financial/" />
        <KpiTile id="ESTIMATE" title="Tax you expect to pay" value={t.estimate ? formatMoney(t.estimate.payable) : null} reason="Enter your estimate." note={t.estimate ? "Your estimate, less tax deducted" : undefined} />
        <KpiTile id="PAID" title="Advance tax paid" value={formatMoney(t.paid)} />
      </KpiGrid>
      <p className="text-[12.5px] text-ink-3">
        {`Figures are for ${formatDate(t.books?.from)} to ${formatDate(t.books?.to)}, from the books of the whole business. Profit in the books is not the same as taxable income: ask your accountant for the tax estimate.`}
      </p>
      {!t.pan && <Callout tone="warning">Add your company with its PAN first. Advance tax is kept for each PAN.</Callout>}
      {t.needed === false && <Callout data-testid="tax-not-needed">{`By your estimate no advance tax is payable: it starts at ${formatMoney(t.minimumTax)} for the year.`}</Callout>}
      {next && (
        <Callout tone={next.status === "OVERDUE" ? "critical" : "info"} data-testid="tax-next">
          {next.status === "OVERDUE" ? `${formatMoney(next.toPay)} was due by ${formatDate(next.dueOn)}. Interest may be charged on late advance tax.` : `Next: pay ${formatMoney(next.toPay)} by ${formatDate(next.dueOn)}.`}
        </Callout>
      )}

      <section className="flex flex-col gap-3" aria-label="Advance tax">
        <div className="flex flex-wrap items-center justify-between gap-3">
          <h2 className="text-[15px] font-medium text-ink">Advance-tax dates</h2>
          {manage && (
            <Button size="sm" variant={t.estimate ? "outline" : "default"} onClick={() => setDialog("estimate")} data-testid="tax-estimate">
              {t.estimate ? "Change estimate" : "Enter estimate"}
            </Button>
          )}
        </div>
        <DataTable
          label="Advance-tax dates"
          data-testid="tax-instalments"
          rows={t.instalments ?? []}
          getKey={(i) => i.dueOn ?? ""}
          emptyTitle="No dates for this year."
          columns={[
            { key: "due", header: "Pay by", cell: (i) => <span className="whitespace-nowrap">{formatDate(i.dueOn)}</span> },
            { key: "percent", header: "In all", numeric: true, cell: (i) => `${i.percent}%` },
            { key: "target", header: "Amount in all", numeric: true, cell: (i) => (i.target ? formatMoney(i.target) : "") },
            { key: "toPay", header: "Still to pay", numeric: true, cell: (i) => (i.toPay ? formatMoney(i.toPay) : "") },
            {
              key: "status",
              header: "Status",
              cell: (i) => {
                const s = instalmentStatus(i.status);
                return s && <Badge tint={s.tint}>{s.label}</Badge>;
              },
            },
          ]}
        />
        <p className="text-[12.5px] text-ink-3">{`${t.law}. Marunthagam reminds you before each date once you have entered an estimate; change the days under Notification settings. Marunthagam doesn't pay or file anything.`}</p>
      </section>

      <section className="flex flex-col gap-3" aria-label="Payments">
        <div className="flex flex-wrap items-center justify-between gap-3">
          <h2 className="text-[15px] font-medium text-ink">Advance tax paid</h2>
          {manage && (
            <Button size="sm" variant="outline" onClick={() => setDialog("payment")} data-testid="tax-pay">
              Record payment
            </Button>
          )}
        </div>
        <DataTable
          label="Advance tax paid"
          data-testid="tax-payments"
          rows={t.payments ?? []}
          getKey={(p) => p.id ?? ""}
          emptyTitle="No payments recorded for this year."
          columns={[
            { key: "on", header: "Paid on", cell: (p) => <span className="whitespace-nowrap">{formatDate(p.paidOn)}</span> },
            { key: "challan", header: "Challan", cell: (p) => <span className="font-mono">{p.challanNo}</span> },
            { key: "amount", header: "Amount", numeric: true, cell: (p) => formatMoney(p.amount) },
            ...(manage
              ? [
                  {
                    key: "do",
                    header: <span className="sr-only">Actions</span>,
                    cell: (p: AdvanceTaxPayment) => (
                      <span className="flex justify-end">
                        <Button size="sm" variant="ghost" aria-label={`Remove the payment of ${formatMoney(p.amount)}`} onClick={() => setRemoving(p)}>
                          Remove
                        </Button>
                      </span>
                    ),
                  },
                ]
              : []),
          ]}
        />
        <p className="text-[12.5px] text-ink-3">These are kept for this page only. Enter the payment in your books as well.</p>
      </section>

      <EstimateDialog open={dialog === "estimate"} onClose={() => setDialog(null)} t={t} />
      <PaymentDialog open={dialog === "payment"} onClose={() => setDialog(null)} t={t} />
      <ConfirmDialog
        open={removing !== null}
        onOpenChange={(o) => !o && setRemoving(null)}
        title={`Remove the payment of ${formatMoney(removing?.amount)}?`}
        description="Only the record here is removed. The tax you paid isn't affected."
        confirmLabel="Remove"
        cancelLabel="Keep it"
        tone="destructive"
        pending={remove.isPending}
        onConfirm={() =>
          removing?.id &&
          remove.mutate(removing.id, { onSuccess: () => toast.success("Payment removed."), onError: (e) => toast.error(problemMessage(e, "Couldn't remove the payment.")), onSettled: () => setRemoving(null) })
        }
      />
    </>
  );
}
