"use client";

import Link from "next/link";
import { useSearchParams } from "next/navigation";
import { useState } from "react";
import type { PrescriptionBillingView, SalesInvoiceSummary } from "@marunthagam/api-client";
import { prescriptionInvoiceLink } from "@marunthagam/validation";
import { Badge, Button, Callout, ConfirmDialog, EmptyState, ReportPage, SearchInput, Skeleton, formatDate, formatDateLong, formatMoney } from "@marunthagam/ui";
import { useSalesInvoice, useSalesInvoices } from "@/features/sales/queries";
import { salesInvoiceHref } from "@/features/sales/utils";
import { useDebouncedValue } from "@/hooks/useDebouncedValue";
import { usePermissions } from "@/hooks/usePermissions";
import { PosBillingScreen } from "@/features/pos/components/PosBillingScreen";
import { BILLING_INVOICE_VIEW, GATE_SETTINGS_HINT, BILLING_LINK, BILLING_MIN_SEARCH, BILLING_NOT_BUILT, BILLING_NOT_BUILT_BANNER, BILLING_VIEW, billingErrorMessage, isBillingDenied, isBillingNotFound } from "../billing";
import { useLinkPrescriptionInvoice, usePrescriptionBilling, usePrescriptionGate } from "../queries";

const HEADER = {
  eyebrow: "Sales / Counter",
  title: "Prescription-linked billing",
  description: "Open a captured prescription and link the sale that supplied it. No patient name, address or phone is shown here.",
};

/**
 * /sales/pos?rx=<id> (POS-06). Counter billing is not built (P6), so nothing here can stop or start a sale: this is the
 * "link a sale to a prescription" side only. P6 billing replaces or extends this screen. Needs compliance.prescription.view
 * (or .link) to open a prescription and compliance.prescription.link to link; the API checks every call again.
 */
export function PrescriptionBillingScreen() {
  const id = useSearchParams().get("rx") ?? "";
  const permissions = usePermissions();
  const canLink = permissions.has(BILLING_LINK);
  const canOpen = permissions.has(BILLING_VIEW) || canLink;
  const settled = !permissions.isPending && !permissions.isError;
  const billing = usePrescriptionBilling(id, canOpen || permissions.isPending);
  const banner = <Callout tone="info"><span data-testid="pb-banner">{BILLING_NOT_BUILT_BANNER}</span></Callout>;

  if (!id) {
    return <PosBillingScreen />;
  }
  if ((settled && !canOpen) || (billing.isError && isBillingDenied(billing.error))) {
    return <ReportPage {...HEADER}>{banner}<div data-testid="pb-denied"><Callout tone="warning">You don&rsquo;t have permission to open prescriptions for billing. Ask the business owner if you need it.</Callout></div></ReportPage>;
  }
  if (billing.isPending) return <ReportPage {...HEADER}>{banner}<Skeleton className="h-48" /></ReportPage>;
  if (billing.isError) {
    const missing = isBillingNotFound(billing.error);
    return (
      <ReportPage {...HEADER}>
        {banner}
        <div data-testid="pb-error">
          <Callout tone={missing ? "warning" : "critical"} action={missing ? undefined : <Button size="sm" variant="outline" onClick={() => void billing.refetch()}>Try again</Button>}>
            {billingErrorMessage(billing.error, "Couldn't open this prescription. Try again.")}
          </Callout>
        </div>
      </ReportPage>
    );
  }

  const rx = billing.data;
  return (
    <ReportPage {...HEADER}>
      {banner}
      <Summary rx={rx} />
      <Medicines rx={rx} />
      {!rx.linkedInvoice && (
        <a className="self-start text-[13.5px] font-medium text-ink underline underline-offset-2" href={`/sales/pos/?prescription=${encodeURIComponent(id)}`} data-testid="pb-bill">
          Bill this prescription at the counter
        </a>
      )}
      {rx.linkedInvoice ? <LinkedSale rx={rx} /> : canLink ? <LinkPanel rx={rx} id={id} /> : (
        <div data-testid="pb-no-link"><Callout tone="warning">You can see this prescription but you don&rsquo;t have permission to link a sale to it.</Callout></div>
      )}
      <NotBuilt />
    </ReportPage>
  );
}

function Fact({ label, value }: { label: string; value: string }) {
  return <div className="min-w-0"><p className="text-[11.5px] uppercase tracking-wide text-ink-3">{label}</p><p className="break-words text-[13.5px] text-ink">{value}</p></div>;
}

function Summary({ rx }: { rx: PrescriptionBillingView }) {
  return (
    <section aria-label="Prescription" data-testid="pb-summary" className="grid gap-3 rounded-panel border border-line bg-raised p-4 sm:grid-cols-2 lg:grid-cols-3">
      <Fact label="Prescription number" value={rx.rxNumber || "Not recorded"} />
      <Fact label="Prescription date" value={rx.rxDate ? formatDateLong(rx.rxDate) : "Not recorded"} />
      <Fact label="Prescriber" value={rx.doctorName || "Not recorded"} />
      <Fact label="Branch" value={rx.branchName || "Branch unavailable"} />
      <Fact label="Drug schedule" value={rx.scheduleLabel || rx.schedule || "Not recorded"} />
    </section>
  );
}

function Medicines({ rx }: { rx: PrescriptionBillingView }) {
  const lines = rx.lines ?? [];
  return (
    <section aria-label="Medicines" className="flex flex-col gap-2 rounded-panel border border-line bg-raised p-4">
      <h2 className="text-[14px] font-medium text-ink">Medicines on the prescription</h2>
      {lines.length === 0 ? (
        <p className="text-[13px] text-ink-3">No medicines were recorded on this prescription.</p>
      ) : (
        <div className="overflow-x-auto">
          <table className="w-full text-left text-[13px]">
            <thead className="text-[12px] text-ink-3"><tr><th className="py-1 pr-3 font-medium">#</th><th className="py-1 pr-3 font-medium">Medicine</th><th className="py-1 font-medium">Quantity</th></tr></thead>
            <tbody>{lines.map((l) => <tr key={l.lineNo} data-testid="pb-line" className="border-t border-line"><td className="py-1 pr-3 tabular-nums">{l.lineNo}</td><td className="py-1 pr-3">{l.drugName}</td><td className="py-1 tabular-nums">{l.quantity}</td></tr>)}</tbody>
          </table>
        </div>
      )}
    </section>
  );
}

function LinkedSale({ rx }: { rx: PrescriptionBillingView }) {
  const permissions = usePermissions();
  const link = rx.linkedInvoice!;
  return (
    <section aria-label="Linked sale" data-testid="pb-linked" className="flex flex-col gap-2 rounded-panel border border-line bg-raised p-4">
      <h2 className="flex items-center gap-2 text-[14px] font-medium text-ink">Linked sale <Badge tint="green">Linked</Badge></h2>
      <p className="text-[13.5px] text-ink">
        This prescription is linked to{" "}
        {permissions.has(BILLING_INVOICE_VIEW) && link.invoiceId ? <Link className="font-mono font-medium underline underline-offset-2" href={salesInvoiceHref(link.invoiceId)}>{link.docNo}</Link> : <span className="font-mono font-medium">{link.docNo}</span>}.
      </p>
      <p className="text-[12.5px] text-ink-3">A link is final. Removing or changing one needs a reversal, which is not built yet.</p>
    </section>
  );
}

function LinkPanel({ rx, id }: { rx: PrescriptionBillingView; id: string }) {
  const permissions = usePermissions();
  const canSearch = permissions.has(BILLING_INVOICE_VIEW);
  const [search, setSearch] = useState("");
  const q = useDebouncedValue(search).trim();
  const searching = q.length >= BILLING_MIN_SEARCH;
  const invoices = useSalesInvoices({ branchId: rx.branchId, status: "POSTED", q: searching ? q : undefined }, 0, canSearch && searching);
  const link = useLinkPrescriptionInvoice(id);
  const [picked, setPicked] = useState<SalesInvoiceSummary | null>(null);
  const [error, setError] = useState<string | null>(null);
  const rows = (invoices.data?.items ?? []).filter((i) => i.id && i.status === "POSTED");
  const tooShort = search.trim().length > 0 && search.trim().length < BILLING_MIN_SEARCH;

  const linkNow = async () => {
    const parsed = prescriptionInvoiceLink.safeParse({ invoiceId: picked?.id });
    if (!parsed.success) { setError(parsed.error.issues[0]?.message ?? "Choose the sale to link."); return; }
    setError(null);
    try {
      await link.mutateAsync({ invoiceId: parsed.data.invoiceId, version: rx.version ?? 0 });
      setPicked(null);
    } catch (e) {
      setPicked(null);
      setError(billingErrorMessage(e, "Couldn't link the sale. Try again."));
    }
  };

  return (
    <section aria-label="Link a sale" data-testid="pb-link-panel" className="flex flex-col gap-3 rounded-panel border border-line bg-raised p-4">
      <div>
        <h2 className="flex items-center gap-2 text-[14px] font-medium text-ink">Link a sale</h2>
        <p className="text-[12.5px] text-ink-3">Only posted sales of {rx.branchName || "this branch"} are listed. The number on the record is copied from the sale.</p>
      </div>
      {error && <div data-testid="pb-link-error"><Callout tone="critical">{error}</Callout></div>}
      {!canSearch ? (
        <Callout tone="warning">You can link sales, but you need permission to see sales invoices to search for one.</Callout>
      ) : (
        <>
          <SearchInput value={search} onChange={setSearch} placeholder="Invoice number or customer" label="Find the sale" slashToFocus={false} data-testid="pb-search" />
          <p className={tooShort ? "text-[12.5px] text-critical" : "text-[12.5px] text-ink-3"}>{tooShort ? "Type at least 2 characters." : "Type 2 or more characters of the invoice number or the customer."}</p>
          {searching && invoices.isError && <Callout tone="critical" action={<Button size="sm" variant="outline" onClick={() => void invoices.refetch()}>Try again</Button>}>{billingErrorMessage(invoices.error, "Couldn't search sales. Try again.")}</Callout>}
          {searching && invoices.isPending && <Skeleton className="h-24" />}
          {searching && invoices.data && rows.length === 0 && <EmptyState title="No posted sale of this branch matches." />}
          {rows.length > 0 && (
            <ul className="divide-y divide-line rounded-panel border border-line" data-testid="pb-results">
              {rows.map((i) => (
                <li key={i.id} className="flex flex-col gap-2 px-3 py-3 sm:flex-row sm:items-center sm:justify-between" data-testid="pb-result">
                  <span className="flex min-w-0 flex-col">
                    <span className="font-mono text-[13px] font-medium text-ink">{i.docNo}</span>
                    <span className="text-[12.5px] text-ink-3">{[formatDate(i.docDate), i.customerName || "Walk-in customer", formatMoney(i.net)].join(" · ")}</span>
                  </span>
                  <Button variant="outline" size="sm" aria-label={`Link ${i.docNo}`} onClick={() => { setError(null); setPicked(i); }}>Link this sale</Button>
                </li>
              ))}
            </ul>
          )}
          {invoices.data && (invoices.data.totalItems ?? 0) > rows.length && rows.length > 0 && <p className="text-[12.5px] text-ink-3">More sales match. Type more of the number to narrow the list.</p>}
        </>
      )}
      <ConfirmDialog
        open={picked !== null}
        onOpenChange={(o) => !o && setPicked(null)}
        title={`Link ${picked?.docNo ?? "this sale"} to this prescription?`}
        description={
          <span className="flex flex-col gap-2">
            <span>The sale&rsquo;s number is stored on the prescription record. A link can&rsquo;t be removed or changed here.</span>
            {picked?.id && <GateCheck rx={rx} id={id} invoiceId={picked.id} />}
          </span>
        }
        confirmLabel="Link sale"
        pending={link.isPending}
        onConfirm={() => void linkNow()}
      />
    </section>
  );
}

/** What the prescription gate says about the chosen sale (POS-06): which medicines need a prescription and whether this one satisfies it. */
function GateCheck({ rx, id, invoiceId }: { rx: PrescriptionBillingView; id: string; invoiceId: string }) {
  const sale = useSalesInvoice(invoiceId);
  const itemIds = Array.from(new Set((sale.data?.lines ?? []).map((l) => l.itemId).filter((x): x is string => Boolean(x))));
  const gate = usePrescriptionGate({ branchId: rx.branchId ?? "", itemIds, prescriptionId: id, invoiceId }, Boolean(sale.data && rx.branchId));
  if (sale.isPending || (itemIds.length > 0 && gate.isPending)) return <span data-testid="pb-gate-loading"><Skeleton className="h-10" /></span>;
  if (sale.isError || gate.isError) return <span data-testid="pb-gate-error"><Callout tone="warning">Couldn&rsquo;t check this sale against the prescription rules. You can still link it.</Callout></span>;
  const d = gate.data;
  if (!d) return <span data-testid="pb-gate"><Callout tone="info">This sale has no medicines to check.</Callout></span>;
  const names = (d.requirements ?? []).map((r) => r.itemName).join(", ");
  return (
    <span data-testid="pb-gate" className="flex flex-col gap-2">
      {!d.required ? <Callout tone="success">No medicine on this sale needs a prescription.</Callout>
        : d.satisfied ? <Callout tone="success">{`This sale has medicines that need a prescription (${names}). This prescription satisfies the check.`}</Callout>
        : <Callout tone="warning">{`${d.problem ?? "This prescription does not satisfy the check."} Medicines that need one: ${names}.`}</Callout>}
      {(d.unconfirmed ?? []).length > 0 && <Callout tone="info">{`${(d.unconfirmed ?? []).map((r) => r.itemName).join(", ")}: the prescription rule is not confirmed, so nothing is blocked. ${GATE_SETTINGS_HINT}`}</Callout>}
    </span>
  );
}

function NotBuilt() {
  return (
    <section aria-label="Not built yet" data-testid="pb-not-built" className="flex flex-col gap-2 rounded-panel border border-dashed border-line-2 p-4">
      <h2 className="flex items-center gap-2 text-[13px] font-medium text-ink-2">Not built yet</h2>
      <ul className="list-disc pl-5 text-[12.5px] text-ink-3">{BILLING_NOT_BUILT.map((t) => <li key={t}>{t}</li>)}</ul>
    </section>
  );
}
