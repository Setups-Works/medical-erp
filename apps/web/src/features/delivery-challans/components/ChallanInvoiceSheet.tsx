"use client";

import Link from "next/link";
import { useState } from "react";
import { toast } from "sonner";
import type { DeliveryChallanDetail } from "@marunthagam/api-client";
import { Button, Callout, Checkbox, Field, Input, Select, Skeleton, formatDate } from "@marunthagam/ui";
import { challanInvoiceForm } from "@marunthagam/validation";
import { FormSheet } from "@/components/FormSheet";
import { usePharmacists } from "@/features/compliance/queries";
import { useIdempotencyKey } from "@/hooks/useIdempotencyKey";
import { useChallanInvoicePlan, useInvoiceChallans } from "../queries";
import { challanErrorMessage, challanStatus } from "../utils";

/**
 * One invoice for the goods this challan carried, and for other sent challans of the same order when ticked. The quantities are fixed by
 * the challans; only the batches can be changed (earliest expiry is filled in). Goods already invoiced from the order, or not in stock,
 * are named and block the invoice. The API checks all of it again.
 */
export function ChallanInvoiceSheet({ challan, onClose }: { challan: DeliveryChallanDetail | null; onClose: () => void }) {
  return (
    <FormSheet open={challan !== null} title={challan ? `Invoice challan ${challan.docNo}` : "Invoice challan"} onClose={onClose}>
      {challan?.id && <Form key={challan.id} id={challan.id} onClose={onClose} />}
    </FormSheet>
  );
}

function Form({ id, onClose }: { id: string; onClose: () => void }) {
  const [ids, setIds] = useState([id]);
  const plan = useChallanInvoicePlan(id, ids);
  const invoice = useInvoiceChallans();
  const key = useIdempotencyKey();
  const pharmacists = usePharmacists({ status: "ACTIVE" }, 0, true);
  const [chosen, setPharmacistId] = useState("");
  const pharmacistId = chosen || (pharmacists.data?.items?.find((p) => p.mine)?.id ?? "");
  const [edits, setEdits] = useState<Record<string, string>>({});
  const [error, setError] = useState<string | null>(null);
  const d = plan.data;
  if (plan.isError) return <Callout tone="critical" data-testid="dci-load-error">{challanErrorMessage(plan.error, "Couldn’t open the invoice for this challan.")}</Callout>;
  if (!d) return <Skeleton className="h-48" />;

  const lines = d.lines ?? [];
  const cell = (line: string | undefined, batch: string | undefined, f: "qty" | "freeQty") => `${line}|${batch}|${f}`;
  const choose = (other: string, on: boolean) => {
    setIds((s) => (on ? [...s, other] : s.filter((x) => x !== other)));
    setEdits({});
    setError(null);
  };
  const submit = () => {
    const rows = lines.flatMap((l) =>
      (l.batches ?? []).map((b) => ({ orderLineId: l.orderLineId ?? "", batchId: b.batchId ?? "", qty: edits[cell(l.orderLineId, b.batchId, "qty")] ?? b.qty ?? "0", freeQty: edits[cell(l.orderLineId, b.batchId, "freeQty")] ?? b.freeQty ?? "0" })),
    );
    const check = challanInvoiceForm(lines.map((l) => ({ orderLineId: l.orderLineId ?? "", itemName: l.itemName ?? "", qty: l.qty ?? "0", freeQty: l.freeQty ?? "0" }))).safeParse({ pharmacistId, rows });
    if (!check.success) return setError(check.error.issues[0]?.message ?? "Check the quantities.");
    setError(null);
    invoice.mutate(
      { body: { challanIds: ids, pharmacistId, lines: check.data.rows.filter((r) => Number(r.qty) > 0 || Number(r.freeQty) > 0).map((r) => ({ ...r, qty: r.qty || "0", freeQty: r.freeQty || "0" })) }, key: key.get() },
      {
        onSuccess: (r) => {
          key.reset();
          toast.success(`Invoice ${r.invoiceNo} made from ${ids.length === 1 ? "the challan" : `${ids.length} challans`}.`);
          onClose();
        },
        onError: (e) => setError(challanErrorMessage(e, "Couldn’t make the invoice.")),
      },
    );
  };
  const others = (d.challans ?? []).filter((c) => c.id !== id);
  return (
    <div className="flex flex-col gap-4" data-testid="dci-form">
      <p className="text-[13px] text-ink-2">{`${d.customerName} · Order ${d.orderNo} · ${d.branchName}`}</p>
      {others.length > 0 && (
        <fieldset className="flex flex-col gap-2">
          <legend className="mb-1 text-[12.5px] text-ink-3">Also on this invoice</legend>
          {others.map((c) => (
            <label key={c.id} className="flex items-center gap-2 text-[13.5px]">
              <Checkbox checked={ids.includes(c.id ?? "")} onChange={(e) => choose(c.id ?? "", e.target.checked)} data-testid="dci-other" />
              <span className="font-mono text-[13px]">{c.docNo}</span>
              <span className="text-ink-3">{`${formatDate(c.docDate ?? "")} · ${challanStatus(c.status).label}`}</span>
            </label>
          ))}
        </fieldset>
      )}
      {lines.map((l) => (
        <section key={l.orderLineId} className="flex flex-col gap-1.5 rounded-card p-3 shadow-[inset_0_0_0_1px_var(--line)]" data-testid="dci-line">
          <div className="flex items-baseline justify-between gap-2">
            <span className="text-[13.5px] font-medium text-ink">{l.itemName}</span>
            <span className="text-[12.5px] tabular-nums text-ink-2">{`${l.qty} sent${l.freeQty !== "0" ? ` + ${l.freeQty} free` : ""}`}</span>
          </div>
          {(l.batches ?? []).map((b) => (
            <div key={b.batchId} className="grid grid-cols-[minmax(0,1fr)_4.5rem_4.5rem] items-center gap-2 text-[12.5px]">
              <span className="truncate text-ink-3">{`${b.batchNo} · exp ${formatDate(b.expiryDate ?? "")} · ${b.onHand} on hand`}</span>
              {(["qty", "freeQty"] as const).map((f) => (
                <Input
                  key={f}
                  inputMode="decimal"
                  className="text-right tabular-nums"
                  aria-label={`${f === "qty" ? "Paid" : "Free"} quantity from ${b.batchNo}`}
                  value={edits[cell(l.orderLineId, b.batchId, f)] ?? b[f] ?? "0"}
                  onChange={(e) => setEdits((s) => ({ ...s, [cell(l.orderLineId, b.batchId, f)]: e.target.value }))}
                  data-testid={`dci-${f}`}
                />
              ))}
            </div>
          ))}
          {l.overOrder !== "0" && <p className="text-[12.5px] text-critical">{`${l.overOrder} already invoiced from the order.`}</p>}
          {l.shortfall !== "0" && <p className="text-[12.5px] text-critical">{`${l.shortfall} not in stock in this branch.`}</p>}
        </section>
      ))}
      {!d.ready && (
        <Callout tone="warning" data-testid="dci-blocked">
          This can&rsquo;t be invoiced yet. An invoice from a challan bills exactly what was sent, so every medicine must be in stock and still pending on the order.
        </Callout>
      )}
      <Field label="Pharmacist on duty" required>
        <Select value={pharmacistId} onValueChange={setPharmacistId} options={(pharmacists.data?.items ?? []).map((p) => ({ value: p.id ?? "", label: p.name ?? "" }))} placeholder="Choose the pharmacist" data-testid="dci-pharmacist" />
      </Field>
      {pharmacists.data?.items?.length === 0 && (
        <p className="text-[12.5px] text-ink-3">
          No active pharmacist is on record. <Link href="/compliance/pharmacists/" className="underline underline-offset-2 hover:text-ink">Add one</Link> first.
        </p>
      )}
      {error && <Callout tone="critical" data-testid="dci-error">{error}</Callout>}
      <div className="flex justify-end gap-2">
        <Button variant="outline" onClick={onClose}>
          Cancel
        </Button>
        <Button onClick={submit} loading={invoice.isPending} disabled={!d.ready || plan.isFetching} data-testid="dci-submit">
          Make the invoice
        </Button>
      </div>
    </div>
  );
}
