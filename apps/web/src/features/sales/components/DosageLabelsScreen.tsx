"use client";

import { useSearchParams } from "next/navigation";
import { useEffect, useState } from "react";
import { Button, Callout, Card, EmptyState, PageHeader, SearchInput, Skeleton } from "@marunthagam/ui";
import { dosageLabelForm, type DosageLabelForm } from "@marunthagam/validation";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { usePrintView, useRecordLabelPrint, useSalesInvoices } from "../queries";
import { PRINT_PERMISSION } from "../printUtils";
import { DosageLabelCard } from "./DosageLabelCard";
import { DosageLabelSheet, type PrintableLabel } from "./DosageLabelSheet";

// Only the labels are on the printed page, one per page of the printer's label stock.
const PRINT_CSS =
  "@media print { body * { visibility: hidden !important; } #dosage-labels, #dosage-labels * { visibility: visible !important; color: black !important; } #dosage-labels { position: absolute; left: 0; top: 0; width: 100%; gap: 0; } .meno-label { break-after: page; border: none !important; } @page { margin: 2mm; } }";

/** /sales/labels (INV-21): pick a bill, type each medicine's directions from the prescription, print. */
export function DosageLabelsScreen() {
  const permissions = usePermissions();
  const allowed = permissions.has(PRINT_PERMISSION);
  const fromLink = useSearchParams().get("id");
  const [picked, setPicked] = useState<string | null>(fromLink);
  const [q, setQ] = useState("");
  const bills = useSalesInvoices({ q: q.trim() || undefined, status: "POSTED" }, 0, allowed && !picked);

  if (!permissions.isPending && !allowed) return <Callout tone="critical">You don&rsquo;t have permission to print labels.</Callout>;
  return (
    <div className="flex flex-col gap-4">
      <PageHeader title="Dosage labels" description="Print a medicine label from a bill. Type the directions as the prescription says them." />
      {picked ? (
        <BillLabels key={picked} id={picked} onBack={() => setPicked(null)} />
      ) : (
        <Card className="flex flex-col gap-3 p-4">
          <SearchInput label="Find a bill" value={q} onChange={setQ} placeholder="Bill number or customer" />
          {bills.isPending ? (
            <Skeleton className="h-32" aria-busy="true" />
          ) : bills.isError ? (
            <Callout tone="critical">{problemMessage(bills.error, "Couldn't load the bills.")}</Callout>
          ) : (bills.data?.items ?? []).length === 0 ? (
            <EmptyState title="No posted bills match." />
          ) : (
            <ul className="flex flex-col divide-y divide-line" data-testid="label-bills">
              {(bills.data?.items ?? []).map((b) => (
                <li key={b.id}>
                  <Button variant="ghost" className="w-full justify-start" onClick={() => setPicked(b.id ?? null)}>
                    {b.docNo}
                  </Button>
                </li>
              ))}
            </ul>
          )}
        </Card>
      )}
    </div>
  );
}

function BillLabels({ id, onBack }: { id: string; onBack: () => void }) {
  const view = usePrintView(id);
  const record = useRecordLabelPrint(id);
  const [forms, setForms] = useState<Record<number, DosageLabelForm>>({});
  const [selected, setSelected] = useState<number[]>([]);
  const [tried, setTried] = useState(false);
  useEffect(() => {
    const style = document.createElement("style");
    style.textContent = PRINT_CSS;
    document.head.appendChild(style);
    return () => style.remove();
  }, []);

  if (view.isPending) return <Skeleton className="h-40" aria-busy="true" />;
  if (view.isError) return <Callout tone="critical">{problemMessage(view.error, "Couldn't open this bill.")}</Callout>;
  const bill = view.data.invoice;
  const head = view.data.letterhead;
  const lines = bill?.lines ?? [];
  const formOf = (lineNo: number, qty: string): DosageLabelForm =>
    forms[lineNo] ?? { patientName: bill?.customer?.name ?? "", quantity: qty, dose: "", frequency: "", timing: "", instructions: "", registerNo: "", externalUse: false };

  const chosen: PrintableLabel[] = lines
    .filter((l) => selected.includes(l.lineNo ?? 0))
    .map((l) => ({ lineNo: l.lineNo ?? 0, medicine: l.itemName ?? "", batch: l.batchNo ?? "", expiry: l.expiryDate ?? "", form: formOf(l.lineNo ?? 0, l.qty ?? "") }));
  const errorsOf = (form: DosageLabelForm) => {
    const parsed = dosageLabelForm.safeParse(form);
    return parsed.success ? {} : Object.fromEntries(parsed.error.issues.map((i) => [String(i.path[0]), i.message]));
  };
  const valid = chosen.length > 0 && chosen.every((c) => dosageLabelForm.safeParse(c.form).success);
  const print = async () => {
    setTried(true);
    if (!valid) return;
    try {
      await record.mutateAsync(chosen.map((c) => c.lineNo));
      window.print();
    } catch {
      /* shown from record.error */
    }
  };

  return (
    <div className="flex flex-col gap-4">
      <div className="flex items-center justify-between gap-2">
        <p className="text-[13.5px] text-ink">Bill {bill?.docNo}</p>
        <Button variant="ghost" size="sm" onClick={onBack}>
          Another bill
        </Button>
      </div>
      <Card className="p-4">
        {lines.length === 0 ? (
          <EmptyState title="This bill has no medicines." />
        ) : (
          <ul className="flex flex-col divide-y divide-line">
            {lines.map((l) => {
              const no = l.lineNo ?? 0;
              const form = formOf(no, l.qty ?? "");
              return (
                <DosageLabelCard
                  key={no}
                  title={l.itemName ?? ""}
                  selected={selected.includes(no)}
                  value={form}
                  errors={tried ? errorsOf(form) : {}}
                  onSelect={(on) => setSelected((s) => (on ? [...s, no] : s.filter((x) => x !== no)))}
                  onChange={(patch) => setForms((f) => ({ ...f, [no]: { ...form, ...patch } }))}
                />
              );
            })}
          </ul>
        )}
      </Card>
      {record.isError && <Callout tone="critical">{problemMessage(record.error, "Couldn't print the labels.")}</Callout>}
      {tried && chosen.length === 0 && <Callout tone="critical">Choose at least one medicine.</Callout>}
      <div className="flex justify-end">
        <Button onClick={() => void print()} loading={record.isPending} data-testid="label-print">
          Print labels
        </Button>
      </div>
      {chosen.length > 0 && (
        <DosageLabelSheet
          supplier={head?.tradeName || head?.companyName || ""}
          address={head?.branchAddress || head?.companyAddress || ""}
          billNo={bill?.docNo ?? ""}
          labels={chosen}
        />
      )}
    </div>
  );
}
