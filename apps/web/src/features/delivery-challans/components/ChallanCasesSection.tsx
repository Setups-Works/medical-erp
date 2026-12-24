/** @jsxImportSource react */
// Printed papers stay in English (PLT-18, ADR-0025).
"use client";

import { useEffect, useState } from "react";
import { toast } from "sonner";
import type { ChallanCase, DeliveryChallanDetail } from "@marunthagam/api-client";
import { Button, Callout, Field, Input, Select, Skeleton } from "@marunthagam/ui";
import { challanCaseForm, type ChallanCaseForm } from "@marunthagam/validation";
import { FormSheet } from "@/components/FormSheet";
import { problemMessage } from "@/lib/problem";
import { useChallanParcels, useSetChallanParcels } from "../queries";

type Draft = { weightKg: string; note: string; lines: { lineNo: string; qty: string }[] };

const fromCase = (c: ChallanCase): Draft => ({ weightKg: c.weightKg ?? "", note: c.note ?? "", lines: (c.lines ?? []).map((l) => ({ lineNo: String(l.lineNo ?? ""), qty: l.qty ?? "" })) });

/**
 * Which medicine goes in which case of a challan (WHS-20): the cases with their lines, what is not in a case yet, a "Print slip" per case (one page each,
 * with the customer and the challan on top) and, while the challan is packed, an editor. The API refuses more pieces of a line than were packed.
 * Needs sales.challan.view; editing needs sales.challan.manage.
 */
export function ChallanCasesSection({ challan, canManage }: { challan: DeliveryChallanDetail; canManage: boolean }) {
  const parcels = useChallanParcels(challan.id ?? null);
  const [editing, setEditing] = useState(false);
  const [printCase, setPrintCase] = useState<number | "all" | null>(null);
  const p = parcels.data;
  const cases = p?.cases ?? [];
  const editable = canManage && challan.status === "PACKED";

  // The browser's print dialog blocks, so the slip is mounted first, printed on the next frame and unmounted after.
  useEffect(() => {
    if (printCase === null) return;
    const done = () => setPrintCase(null);
    window.addEventListener("afterprint", done, { once: true });
    const frame = requestAnimationFrame(() => window.print());
    return () => {
      cancelAnimationFrame(frame);
      window.removeEventListener("afterprint", done);
    };
  }, [printCase]);

  if (parcels.isError) return <Callout tone="warning">{problemMessage(parcels.error, "Couldn't load the cases.")}</Callout>;
  if (!p) return <Skeleton className="h-16" />;
  const slips = printCase === null ? [] : printCase === "all" ? cases : cases.filter((c) => c.caseNo === printCase);
  return (
    <section className="flex flex-col gap-2" data-testid="dc-cases">
      <div className="flex flex-wrap items-center justify-between gap-2 print:hidden">
        <h3 className="text-[14px] font-semibold text-ink">Cases</h3>
        <span className="flex gap-2">
          {cases.length > 0 && <Button size="sm" variant="outline" onClick={() => setPrintCase("all")} data-testid="dc-print-slips">Print all case slips</Button>}
          {editable && <Button size="sm" variant="outline" onClick={() => setEditing(true)} data-testid="dc-edit-cases">{cases.length ? "Change cases" : "Set cases"}</Button>}
        </span>
      </div>
      {cases.length === 0 ? (
        <p className="text-[13px] text-ink-3 print:hidden" data-testid="dc-cases-empty">No case is recorded yet. {editable ? "Set the cases to print a packing slip for each." : ""}</p>
      ) : (
        <ul className="flex flex-col gap-2 print:hidden">
          {cases.map((c) => (
            <li key={c.caseNo} className="rounded-card border border-hairline p-2.5" data-testid="dc-case">
              <div className="flex items-center justify-between gap-2">
                <span className="text-[13.5px] font-medium text-ink">Case {c.caseNo}{c.weightKg ? ` · ${c.weightKg} kg` : ""}</span>
                <Button size="sm" variant="ghost" onClick={() => setPrintCase(c.caseNo ?? 0)} data-testid="dc-print-case">Print slip</Button>
              </div>
              {c.note && <p className="text-[12.5px] text-ink-3">{c.note}</p>}
              <ul className="mt-1 text-[13px] text-ink-2">
                {(c.lines ?? []).map((l) => (<li key={l.lineNo} className="flex justify-between gap-3"><span className="truncate">{l.itemName}</span><span className="tabular-nums">{l.qty}</span></li>))}
              </ul>
            </li>
          ))}
        </ul>
      )}
      {(p.unassigned ?? []).length > 0 && cases.length > 0 && (
        <p className="text-[12.5px] text-ink-3 print:hidden" data-testid="dc-unassigned">
          Not in a case yet: {(p.unassigned ?? []).map((u) => `${u.itemName} ${u.qty}`).join(", ")}.
        </p>
      )}
      {slips.length > 0 && (
        <div className="hidden print:block" data-testid="dc-slips">
          {slips.map((c) => (
            <div key={c.caseNo} className="break-after-page p-4">
              <h2 className="text-[16px] font-semibold">Packing slip · case {c.caseNo} of {cases.length}</h2>
              <p className="text-[13px]">Challan {p.docNo} · {p.customerName} · order {p.orderNo}</p>
              {c.weightKg && <p className="text-[13px]">Weight {c.weightKg} kg</p>}
              {c.note && <p className="text-[13px]">{c.note}</p>}
              <table className="mt-3 w-full text-[13px]">
                <thead><tr><th className="text-left">Medicine</th><th className="text-right">Qty</th></tr></thead>
                <tbody>{(c.lines ?? []).map((l) => (<tr key={l.lineNo}><td>{l.itemName}</td><td className="text-right tabular-nums">{l.qty}</td></tr>))}</tbody>
              </table>
            </div>
          ))}
        </div>
      )}
      <FormSheet open={editing} title={`Cases of ${challan.docNo ?? "the challan"}`} onClose={() => setEditing(false)}>
        {editing && <CasesForm challan={challan} initial={cases.map(fromCase)} onDone={() => setEditing(false)} />}
      </FormSheet>
    </section>
  );
}

function CasesForm({ challan, initial, onDone }: { challan: DeliveryChallanDetail; initial: Draft[]; onDone: () => void }) {
  const save = useSetChallanParcels();
  const [drafts, setDrafts] = useState<Draft[]>(initial.length ? initial : [{ weightKg: "", note: "", lines: [{ lineNo: "", qty: "" }] }]);
  const [errors, setErrors] = useState<Record<string, string>>({});
  const [error, setError] = useState<string | null>(null);
  const lineOptions = (challan.lines ?? []).map((l) => ({ value: String(l.lineNo), label: `${l.itemName} (${(Number(l.qty) + Number(l.freeQty)).toString()} packed)` }));
  const edit = (i: number, patch: Partial<Draft>) => setDrafts((d) => d.map((x, k) => (k === i ? { ...x, ...patch } : x)));
  const editLine = (i: number, j: number, patch: Partial<Draft["lines"][number]>) => setDrafts((d) => d.map((x, k) => (k === i ? { ...x, lines: x.lines.map((l, m) => (m === j ? { ...l, ...patch } : l)) } : x)));
  const submit = () => {
    const found: Record<string, string> = {};
    const body = drafts.map((d, i) => {
      const form: ChallanCaseForm = { weightKg: d.weightKg, note: d.note, lines: d.lines.map((l) => ({ lineNo: Number(l.lineNo) || 0, qty: l.qty })) };
      const check = challanCaseForm.safeParse(form);
      if (!check.success) check.error.issues.forEach((is) => { found[`${i}.${is.path.join(".")}`] = is.message; });
      return { weightKg: d.weightKg.trim() || undefined, note: d.note.trim() || undefined, lines: form.lines.map((l) => ({ lineNo: l.lineNo, qty: l.qty.trim() })) };
    });
    setErrors(found);
    if (Object.keys(found).length > 0) return;
    setError(null);
    save.mutate({ id: challan.id ?? "", version: challan.version ?? 0, cases: body }, { onSuccess: () => { toast.success("Cases saved."); onDone(); }, onError: (e) => setError(problemMessage(e, "Couldn’t save the cases.")) });
  };
  return (
    <div className="flex flex-col gap-4" data-testid="cases-form">
      {error && <Callout tone="critical" data-testid="cases-error">{error}</Callout>}
      {drafts.map((d, i) => (
        <fieldset key={i} className="flex flex-col gap-2 rounded-card border border-hairline p-3">
          <legend className="px-1 text-[13px] font-medium text-ink">Case {i + 1}</legend>
          <div className="grid grid-cols-2 gap-2">
            <Field label="Weight (kg)" optional error={errors[`${i}.weightKg`]}><Input inputMode="decimal" value={d.weightKg} onChange={(e) => edit(i, { weightKg: e.target.value })} data-testid="case-weight" /></Field>
            <Field label="Note" optional error={errors[`${i}.note`]}><Input value={d.note} onChange={(e) => edit(i, { note: e.target.value })} /></Field>
          </div>
          {d.lines.map((l, j) => (
            <div key={j} className="grid grid-cols-[1fr_6rem_auto] items-start gap-2">
              <Field label="Medicine" error={errors[`${i}.lines.${j}.lineNo`]}><Select value={l.lineNo} onValueChange={(v) => editLine(i, j, { lineNo: v })} options={lineOptions} placeholder="Choose" data-testid="case-line" /></Field>
              <Field label="Qty" error={errors[`${i}.lines.${j}.qty`]}><Input inputMode="decimal" value={l.qty} onChange={(e) => editLine(i, j, { qty: e.target.value })} data-testid="case-qty" /></Field>
              <Button size="sm" variant="ghost" className="mt-6" disabled={d.lines.length === 1} onClick={() => edit(i, { lines: d.lines.filter((_, m) => m !== j) })}>Remove</Button>
            </div>
          ))}
          {errors[`${i}.lines`] && <p role="alert" className="text-[12.5px] text-critical">{errors[`${i}.lines`]}</p>}
          <div className="flex gap-2">
            <Button size="sm" variant="outline" onClick={() => edit(i, { lines: [...d.lines, { lineNo: "", qty: "" }] })} data-testid="case-add-line">Add a medicine</Button>
            {drafts.length > 1 && <Button size="sm" variant="ghost" onClick={() => setDrafts((x) => x.filter((_, k) => k !== i))}>Remove case</Button>}
          </div>
        </fieldset>
      ))}
      <div className="flex justify-between gap-2">
        <Button variant="outline" onClick={() => setDrafts((d) => [...d, { weightKg: "", note: "", lines: [{ lineNo: "", qty: "" }] }])} data-testid="case-add">Add a case</Button>
        <Button onClick={submit} loading={save.isPending} data-testid="cases-save">Save cases</Button>
      </div>
    </div>
  );
}
