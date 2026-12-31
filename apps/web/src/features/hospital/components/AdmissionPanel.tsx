"use client";

import { useState } from "react";
import { toast } from "sonner";
import { Badge, Button, Callout, Card, ConfirmDialog, Field, Input, formatMoney, Select, Skeleton, formatDate } from "@marunthagam/ui";
import { formErrors, indentForm } from "@marunthagam/validation";
import { problemMessage } from "@/lib/problem";
import { useAddBill, useAdmission, useCancelAdmission, useCloseIndent, useDischarge, useRaiseIndent, useStartClaim } from "../queries";

type Line = { itemName: string; qty: string };
const EMPTY: Line = { itemName: "", qty: "" };

/** One admission: ward indents, the bills put on it, who pays what, and discharge (INT-09, INT-13, INT-14). */
export function AdmissionPanel({ id, onClose }: { id: string; onClose: () => void }) {
  const detail = useAdmission(id);
  const raise = useRaiseIndent(id);
  const close = useCloseIndent();
  const addBill = useAddBill(id);
  const discharge = useDischarge(id);
  const cancel = useCancelAdmission(id);
  const claim = useStartClaim();
  const [refNo, setRefNo] = useState("");
  const [lines, setLines] = useState<Line[]>([EMPTY]);
  const [errors, setErrors] = useState<Record<string, string>>({});
  const [billNo, setBillNo] = useState("");
  const [indentId, setIndentId] = useState("");
  const [asking, setAsking] = useState<"discharge" | "cancel" | null>(null);
  const [error, setError] = useState<string | null>(null);
  if (detail.isError) return <Callout tone="critical">{problemMessage(detail.error, "Couldn’t load the admission.")}</Callout>;
  if (!detail.data?.admission || !detail.data.statement) return <Skeleton className="h-48" />;
  const a = detail.data.admission;
  const s = detail.data.statement;
  const indents = detail.data.indents ?? [];
  const open = a.status === "ADMITTED" && detail.data.canManage;
  const fail = (e: unknown) => setError(problemMessage(e, "Couldn’t do that. Try again."));
  const run = <T,>(promise: Promise<T>, done: string) => { setError(null); return promise.then(() => toast.success(done)).catch(fail); };

  const submitIndent = () => {
    const found = formErrors(indentForm.safeParse({ refNo, lines }));
    setErrors(found);
    if (Object.keys(found).length > 0) return;
    void run(raise.mutateAsync({ refNo: refNo.trim(), lines: lines.map((l) => ({ itemName: l.itemName.trim(), qty: Number(l.qty) })) }).then(() => { setRefNo(""); setLines([EMPTY]); }), "Indent raised.");
  };

  return (
    <Card className="flex flex-col gap-4 p-4" data-testid="admission">
      <div className="flex flex-wrap items-start justify-between gap-2">
        <div>
          <h2 className="text-[15px] font-medium text-ink">{a.ipNo} · {a.patientName}</h2>
          <p className="text-[13px] text-ink-3">Ward {a.ward}{a.bed ? `, bed ${a.bed}` : ""} · admitted {formatDate(a.admittedOn ?? "")}{a.payerName ? ` · ${a.payerName}` : ""}</p>
        </div>
        <div className="flex items-center gap-2"><Badge tint={a.status === "ADMITTED" ? "green" : undefined}>{a.status}</Badge><Button variant="ghost" size="sm" onClick={onClose}>Close</Button></div>
      </div>
      {error && <Callout tone="critical">{error}</Callout>}

      <section className="flex flex-col gap-2">
        <h3 className="text-[13.5px] font-medium text-ink">Ward indents</h3>
        {indents.length === 0 && <p className="text-[13px] text-ink-3">No indent yet.</p>}
        {indents.map((i) => (
          <div key={i.id} className="flex flex-wrap items-center gap-2 text-[13px] text-ink-2" data-testid={`indent-${i.refNo}`}>
            <span className="flex-1">{i.refNo}: {(i.lines ?? []).map((l) => `${l.itemName} × ${l.qty}`).join(", ")}</span>
            <Badge>{i.status}</Badge>
            {open && (i.status === "OPEN" || i.status === "PARTIAL") && <Button size="sm" variant="ghost" onClick={() => run(close.mutateAsync({ id: i.id ?? "", status: "ISSUED" }), "Indent closed.")}>Mark issued</Button>}
            {open && i.status === "OPEN" && <Button size="sm" variant="ghost" onClick={() => run(close.mutateAsync({ id: i.id ?? "", status: "CANCELLED" }), "Indent cancelled.")}>Cancel indent</Button>}
          </div>
        ))}
        {open && (
          <div className="flex flex-col gap-2 border-t border-hair pt-2">
            <Field label="Indent number" error={errors.refNo}><Input value={refNo} maxLength={40} onChange={(e) => setRefNo(e.target.value)} data-testid="indent-ref" /></Field>
            {lines.map((l, n) => (
              <div key={n} className="grid gap-2 sm:grid-cols-[1fr_8rem]">
                <Field label={`Medicine ${n + 1}`} error={errors[`lines.${n}.itemName`]}><Input value={l.itemName} maxLength={200} onChange={(e) => setLines(lines.map((x, k) => (k === n ? { ...x, itemName: e.target.value } : x)))} data-testid={`indent-item-${n}`} /></Field>
                <Field label="Quantity" error={errors[`lines.${n}.qty`]}><Input inputMode="decimal" value={l.qty} onChange={(e) => setLines(lines.map((x, k) => (k === n ? { ...x, qty: e.target.value } : x)))} data-testid={`indent-qty-${n}`} /></Field>
              </div>
            ))}
            <div className="flex flex-wrap gap-2">
              <Button variant="ghost" size="sm" onClick={() => setLines([...lines, EMPTY])}>Add a medicine</Button>
              <Button variant="outline" loading={raise.isPending} onClick={submitIndent} data-testid="indent-raise">Raise indent</Button>
            </div>
          </div>
        )}
      </section>

      <section className="flex flex-col gap-2">
        <h3 className="text-[13.5px] font-medium text-ink">IP pharmacy bill{s.frozen ? " (final)" : ""}</h3>
        {(s.bills ?? []).map((b) => <p key={b.invoiceId} className="flex justify-between gap-2 text-[13px] text-ink-2"><span>{b.docNo} · {formatDate(b.docDate ?? "")}{Number(b.returned) > 0 ? " · part returned" : ""}</span>{formatMoney(b.net ?? "0")}</p>)}
        <dl className="grid grid-cols-2 gap-1 border-t border-hair pt-2 text-[13px] text-ink-2" data-testid="ip-totals">
          <dt>Total after returns</dt><dd className="text-right">{formatMoney(s.net ?? "0")}</dd>
          <dt>Patient pays</dt><dd className="text-right">{formatMoney(s.patientShare ?? "0")}</dd>
          <dt>{s.payerName ?? "Payer"} pays</dt><dd className="text-right">{formatMoney(s.payerShare ?? "0")}</dd>
        </dl>
        {open && (
          <div className="grid gap-2 sm:grid-cols-[1fr_1fr_auto] sm:items-end">
            <Field label="Bill number made at the counter"><Input value={billNo} maxLength={40} onChange={(e) => setBillNo(e.target.value)} data-testid="bill-no" /></Field>
            <Field label="For indent (optional)"><Select value={indentId || undefined} onValueChange={setIndentId} options={indents.filter((i) => i.status !== "CANCELLED").map((i) => ({ value: i.id ?? "", label: i.refNo ?? "" }))} placeholder="None" aria-label="For indent" /></Field>
            <Button variant="outline" disabled={!billNo.trim()} loading={addBill.isPending} data-testid="bill-add" onClick={() => run(addBill.mutateAsync({ billNo: billNo.trim(), indentId: indentId || undefined }).then(() => setBillNo("")), "Bill added.")}>Add bill</Button>
          </div>
        )}
        <p className="text-[12.5px] text-ink-3">Returns from the ward are made as sales returns against the bill; they come off this total.</p>
      </section>

      <div className="flex flex-wrap gap-2">
        {open && <Button onClick={() => setAsking("discharge")} data-testid="discharge">Discharge</Button>}
        {open && (s.bills ?? []).length === 0 && <Button variant="ghost" onClick={() => setAsking("cancel")}>Cancel admission</Button>}
        {a.status === "DISCHARGED" && a.payerId && detail.data.canManage && <Button variant="outline" loading={claim.isPending} data-testid="claim-start" onClick={() => run(claim.mutateAsync(id), "Claim started. See the Claims tab.")}>Start claim</Button>}
      </div>
      <ConfirmDialog open={asking !== null} onOpenChange={(o) => !o && setAsking(null)} title={asking === "cancel" ? "Cancel this admission?" : "Discharge this patient?"}
        description={asking === "cancel" ? "Use this only when the admission was entered by mistake." : "The IP bill is frozen. No more bills or indents can be added."}
        confirmLabel={asking === "cancel" ? "Cancel admission" : "Discharge"} tone={asking === "cancel" ? "destructive" : undefined} pending={discharge.isPending || cancel.isPending}
        onConfirm={() => { const task = asking === "cancel" ? cancel.mutateAsync(undefined) : discharge.mutateAsync(undefined); setAsking(null); void run(task, asking === "cancel" ? "Admission cancelled." : "Discharged."); }} />
    </Card>
  );
}
