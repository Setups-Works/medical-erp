"use client";

import Link from "next/link";
import { useSearchParams } from "next/navigation";
import { useState } from "react";
import { toast } from "sonner";
import type { WholesaleDispatch } from "@marunthagam/api-client";
import { Badge, Button, Callout, Card, DatePicker, Field, Input, PageHeader, Skeleton, formatDate, formatInstantInZone, formatMoney } from "@marunthagam/ui";
import { dispatchForm } from "@marunthagam/validation";
import { FormSheet } from "@/components/FormSheet";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { CancelEInvoice } from "./CancelEInvoice";
import { useMakeEInvoice, useSaveDispatch, useWholesaleInvoice } from "../queries";

const ZONE = "Asia/Kolkata";

/**
 * Wholesale invoice (/wholesale/invoices/[id], served at /wholesale/invoices/detail?id=): one posted invoice with the combined distributor bill
 * (sales, less sales return, less breakage / expiry return, add replacement, netted; every credit note keeps its own number), the dispatch details,
 * the additional charges and the e-invoice. E-invoicing is off until it is set up in Settings; the built-in test provider makes test IRNs only.
 * Needs sales.invoice.view; the API checks every call (dispatch: sales.invoice.dispatch, e-invoice: sales.invoice.einvoice).
 */
export function WholesaleInvoiceScreen() {
  const id = useSearchParams().get("id") ?? "";
  const permissions = usePermissions();
  const q = useWholesaleInvoice(permissions.has("sales.invoice.view") || permissions.isPending ? id : "");
  const [editing, setEditing] = useState(false);
  const denied = !permissions.isPending && !permissions.isError && !permissions.has("sales.invoice.view");
  if (denied) {
    return (
      <div className="flex flex-col gap-4"><PageHeader eyebrow="Wholesale" title="Wholesale invoice" /><Callout tone="warning">You don&rsquo;t have permission to see sales invoices. Ask the business owner if you need it.</Callout></div>
    );
  }
  if (q.isError) {
    return (
      <div className="flex flex-col gap-4"><PageHeader eyebrow="Wholesale" title="Wholesale invoice" /><Callout tone="critical">{problemMessage(q.error, "Couldn’t open this invoice.")}</Callout></div>
    );
  }
  if (!id) {
    return (
      <div className="flex flex-col gap-4"><PageHeader eyebrow="Wholesale" title="Wholesale invoice" /><Callout tone="info">Open an invoice from <Link href="/sales/invoices/" className="underline underline-offset-2">Sales invoices</Link> to see it here.</Callout></div>
    );
  }
  const v = q.data;
  if (!v) return <div className="flex flex-col gap-4"><PageHeader eyebrow="Wholesale" title="Wholesale invoice" /><Skeleton className="h-64" /></div>;
  const inv = v.invoice;
  return (
    <div className="flex flex-col gap-4" data-testid="whi">
      <PageHeader eyebrow="Wholesale" title={inv?.docNo ?? "Wholesale invoice"} description={`${inv?.customer?.name ?? "Walk-in"} · ${formatDate(inv?.docDate ?? "")} · ${inv?.branchName ?? ""}`} />
      <div className="flex flex-wrap items-center gap-2">
        <Badge tint={inv?.status === "POSTED" ? "green" : "slate"}>{inv?.status === "POSTED" ? "Posted" : inv?.status}</Badge>
        {v.einvoice?.irn && <Badge tint={v.einvoice.cancelledAt ? "slate" : "blue"}>{v.einvoice.cancelledAt ? "E-invoice cancelled" : "E-invoice"}</Badge>}
        <Link href={`/sales/invoices/detail/?id=${encodeURIComponent(inv?.id ?? "")}`} className="text-[13px] text-ink underline underline-offset-4">Invoice details</Link>
        <Link href={`/sales/invoices/print/?id=${encodeURIComponent(inv?.id ?? "")}`} className="text-[13px] text-ink underline underline-offset-4" data-testid="whi-print">Print (A4)</Link>
      </div>

      <Card className="flex flex-col gap-3" data-testid="whi-combined">
        <h2 className="text-[14px] font-medium text-ink">Combined distributor bill</h2>
        <ul className="flex flex-col divide-y divide-line">
          {(v.combined?.sections ?? []).map((s) => (
            <li key={s.section} className="flex flex-col gap-1 py-2 text-[13px]" data-testid={`whi-section-${s.section}`}>
              <div className="flex items-baseline justify-between gap-3">
                <span className="font-medium text-ink">{s.label}</span>
                <span className="tabular-nums text-ink">{s.sign && s.sign < 0 ? "− " : ""}{formatMoney(s.total)}</span>
              </div>
              {(s.documents ?? []).map((d) => (
                <span key={d.docNo} className="flex justify-between gap-3 text-[12.5px] text-ink-3"><span className="font-mono">{d.docNo} · {formatDate(d.date ?? "")}</span><span className="tabular-nums">taxable {formatMoney(d.taxable)} + tax {formatMoney(d.tax)}</span></span>
              ))}
            </li>
          ))}
          <li className="flex justify-between gap-3 py-2 text-[13px]"><span className="text-ink-3">Charges (freight, insurance, packing, other)</span><span className="tabular-nums">{formatMoney(v.combined?.charges)}</span></li>
          <li className="flex justify-between gap-3 py-2 text-[13px]"><span className="text-ink-3">GST on charges</span><span className="tabular-nums">{formatMoney(v.combined?.chargesGst)}</span></li>
          <li className="flex justify-between gap-3 py-2 text-[13px]"><span className="text-ink-3">Round off, TCS and TDS</span><span className="tabular-nums">{formatMoney(v.combined?.other)}</span></li>
          <li className="flex justify-between gap-3 py-2 text-[14px] font-medium text-ink"><span>Net payable</span><span className="tabular-nums" data-testid="whi-net">{formatMoney(v.combined?.netPayable)}</span></li>
        </ul>
        <p className="text-[12.5px] text-ink-3">The tax invoice and each credit note stay separate documents with their own numbers; this bill adds them up.</p>
      </Card>

      <Card className="flex flex-col gap-3" data-testid="whi-dispatch">
        <div className="flex items-center justify-between gap-3">
          <h2 className="text-[14px] font-medium text-ink">Dispatch details</h2>
          {v.canDispatch && <Button variant="outline" size="sm" onClick={() => setEditing(true)} data-testid="whi-dispatch-edit">{v.dispatch ? "Change" : "Add"}</Button>}
        </div>
        {v.dispatch ? (
          <dl className="grid grid-cols-[auto_1fr] gap-x-6 gap-y-1 text-[13px]">
            {[["Order", [v.dispatch.orderNo, v.dispatch.orderDate ? formatDate(v.dispatch.orderDate) : ""].filter(Boolean).join(" · ")], ["L.R.", [v.dispatch.lrNo, v.dispatch.lrDate ? formatDate(v.dispatch.lrDate) : ""].filter(Boolean).join(" · ")], ["Transporter", v.dispatch.transporterName], ["Vehicle", v.dispatch.vehicleNo], ["Cases", v.dispatch.cases?.toString()], ["Weight", v.dispatch.weightKg ? `${v.dispatch.weightKg} kg` : ""]].map(([k, val]) => val ? (<><dt key={`${k}-k`} className="text-ink-3">{k}</dt><dd key={`${k}-v`} className="text-ink">{val}</dd></>) : null)}
          </dl>
        ) : (
          <p className="text-[13px] text-ink-3">No dispatch details yet.</p>
        )}
      </Card>

      {(v.charges ?? []).length > 0 && (
        <Card className="flex flex-col gap-2" data-testid="whi-charges">
          <h2 className="text-[14px] font-medium text-ink">Additional charges</h2>
          <ul className="flex flex-col divide-y divide-line text-[13px]">
            {(v.charges ?? []).map((c) => (<li key={c.kind} className="flex justify-between gap-3 py-1.5"><span>{c.label}</span><span className="tabular-nums">{formatMoney(c.amount)} + GST {formatMoney(c.gstAmount)} ({c.gstRate}%)</span></li>))}
          </ul>
        </Card>
      )}

      <EInvoiceCard id={id} v={v} />

      <FormSheet open={editing} title="Dispatch details" onClose={() => setEditing(false)}>
        <DispatchForm id={id} current={v.dispatch ?? null} onDone={() => setEditing(false)} />
      </FormSheet>
    </div>
  );
}

function EInvoiceCard({ id, v }: { id: string; v: NonNullable<ReturnType<typeof useWholesaleInvoice>["data"]> }) {
  const make = useMakeEInvoice();
  const [error, setError] = useState<string | null>(null);
  const e = v.einvoice;
  return (
    <Card className="flex flex-col gap-2" data-testid="whi-einvoice">
      <h2 className="text-[14px] font-medium text-ink">E-invoice</h2>
      {e?.irn ? (
        <>
        <dl className="grid grid-cols-[auto_1fr] gap-x-6 gap-y-1 text-[13px]">
          <dt className="text-ink-3">IRN</dt><dd className="break-all font-mono text-[12px] text-ink" data-testid="whi-irn">{e.irn}</dd>
          <dt className="text-ink-3">Acknowledgement</dt><dd className="text-ink">{e.ackNo} · {formatInstantInZone(e.ackAt, ZONE)}</dd>
          <dt className="text-ink-3">Issued by</dt><dd className="text-ink">{e.issuedBy === "TEST" ? "Test provider (not registered with the government portal)" : e.issuedBy}</dd>
          {e.cancelledAt && <><dt className="text-ink-3">Cancelled</dt><dd className="text-ink" data-testid="whi-einvoice-cancelled">{formatInstantInZone(e.cancelledAt, ZONE)} · {e.cancelReason}</dd></>}
        </dl>
        {e.canCancel && <CancelEInvoice id={id} e={e} zone={ZONE} />}
        </>
      ) : (
        <>
          <p className="text-[13px] text-ink-2">{e?.applicable ? "E-invoicing applies to your turnover." : "E-invoicing is not needed at the turnover entered in Settings."}</p>
          {e?.reason && <p className="text-[12.5px] text-ink-3" data-testid="whi-einvoice-reason">{e.reason}</p>}
          {error && <Callout tone="critical" data-testid="whi-einvoice-error">{error}</Callout>}
          {e?.canGenerate && (
            <div><Button onClick={() => { setError(null); make.mutate({ id }, { onSuccess: () => toast.success("E-invoice made."), onError: (err) => setError(problemMessage(err, "Couldn’t make the e-invoice.")) }); }} loading={make.isPending} data-testid="whi-einvoice-make">Make the e-invoice</Button></div>
          )}
        </>
      )}
    </Card>
  );
}

function DispatchForm({ id, current, onDone }: { id: string; current: WholesaleDispatch | null; onDone: () => void }) {
  const save = useSaveDispatch();
  const [f, setF] = useState({ orderNo: current?.orderNo ?? "", orderDate: current?.orderDate ?? "", lrNo: current?.lrNo ?? "", lrDate: current?.lrDate ?? "", transporterName: current?.transporterName ?? "", vehicleNo: current?.vehicleNo ?? "", cases: current?.cases?.toString() ?? "", weightKg: current?.weightKg ?? "" });
  const [errors, setErrors] = useState<Record<string, string>>({});
  const [error, setError] = useState<string | null>(null);
  const set = (k: keyof typeof f) => (e: React.ChangeEvent<HTMLInputElement>) => setF((s) => ({ ...s, [k]: e.target.value }));
  const submit = () => {
    const check = dispatchForm.safeParse(f);
    if (!check.success) return setErrors(Object.fromEntries(check.error.issues.map((i) => [String(i.path[0]), i.message])));
    setErrors({});
    setError(null);
    save.mutate({ id, version: current?.version, body: { orderNo: f.orderNo.trim() || undefined, orderDate: f.orderDate || undefined, lrNo: f.lrNo.trim() || undefined, lrDate: f.lrDate || undefined, transporterName: f.transporterName.trim() || undefined, vehicleNo: f.vehicleNo.trim() || undefined, cases: f.cases ? Number(f.cases) : undefined, weightKg: f.weightKg.trim() || undefined } },
      { onSuccess: () => { toast.success("Dispatch details saved."); onDone(); }, onError: (e) => setError(problemMessage(e, "Couldn’t save the dispatch details.")) });
  };
  return (
    <div className="flex flex-col gap-3" data-testid="whi-dispatch-form">
      {error && <Callout tone="critical">{error}</Callout>}
      <Field label="Order number" error={errors.orderNo}><Input value={f.orderNo} onChange={set("orderNo")} maxLength={40} data-testid="whi-order-no" /></Field>
      <Field label="Order date" error={errors.orderDate}><DatePicker value={f.orderDate} onChange={(v) => setF((s) => ({ ...s, orderDate: v }))} /></Field>
      <Field label="L.R. number" error={errors.lrNo}><Input value={f.lrNo} onChange={set("lrNo")} maxLength={30} /></Field>
      <Field label="L.R. date" error={errors.lrDate}><DatePicker value={f.lrDate} onChange={(v) => setF((s) => ({ ...s, lrDate: v }))} /></Field>
      <Field label="Transporter" error={errors.transporterName}><Input value={f.transporterName} onChange={set("transporterName")} maxLength={200} /></Field>
      <Field label="Vehicle number" error={errors.vehicleNo}><Input value={f.vehicleNo} onChange={set("vehicleNo")} maxLength={15} data-testid="whi-vehicle" /></Field>
      <Field label="Number of cases" error={errors.cases}><Input inputMode="numeric" value={f.cases} onChange={set("cases")} /></Field>
      <Field label="Weight (kg)" error={errors.weightKg}><Input inputMode="decimal" value={f.weightKg} onChange={set("weightKg")} /></Field>
      <div className="flex justify-end"><Button onClick={submit} loading={save.isPending} data-testid="whi-dispatch-save">Save</Button></div>
    </div>
  );
}
