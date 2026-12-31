"use client";

import { useState } from "react";
import { toast } from "sonner";
import { isApiError, type BatchDetail, type MrpRevision } from "@marunthagam/api-client";
import { Badge, Button, Callout, Card, DatePicker, Field, Input, Segmented, Textarea, formatDate, formatMoney } from "@marunthagam/ui";
import { mrpRevisionForm } from "@marunthagam/validation";
import { usePermissions } from "@/hooks/usePermissions";
import { indiaToday } from "@/features/platform/utils";
import { problemMessage } from "@/lib/problem";
import { useMrpRevisionActions, useMrpRevisions } from "../queries";
import { MRP_REVISE_PERMISSION, formatQty } from "../utils";

type Errors = Partial<Record<"mrp" | "ptr" | "effectiveFrom" | "reason", string>>;

/**
 * MRP revision (INV-19) on Batch details: the new price the manufacturer notified, for this batch or every batch of the medicine above
 * it, in all branches, today or from a later day. Below it, the changes made so far with the packs to relabel. Everyone who sees stock
 * sees the changes; making one needs inventory.mrp.revise.
 */
export function MrpRevisionCard({ batch }: { batch: BatchDetail }) {
  const canRevise = usePermissions().has(MRP_REVISE_PERMISSION);
  const revisions = useMrpRevisions(batch.itemId ?? "");
  const { create, cancel } = useMrpRevisionActions();
  const [scope, setScope] = useState<"batch" | "all">("batch");
  const [mrp, setMrp] = useState("");
  const [ptr, setPtr] = useState("");
  const [from, setFrom] = useState(() => indiaToday());
  const [reason, setReason] = useState("");
  const [errors, setErrors] = useState<Errors>({});
  const [error, setError] = useState<string>();

  const save = async () => {
    setError(undefined);
    const parsed = mrpRevisionForm(indiaToday()).safeParse({ mrp, ptr, effectiveFrom: from, reason });
    if (!parsed.success) {
      return setErrors(Object.fromEntries(parsed.error.issues.reverse().map((i) => [i.path[0], i.message])) as Errors);
    }
    setErrors({});
    const v = parsed.data;
    try {
      const done = await create.mutateAsync({ itemId: batch.itemId ?? "", batchId: scope === "batch" ? batch.id : undefined, mrp: v.mrp, ptr: v.ptr || undefined, effectiveFrom: v.effectiveFrom, reason: v.reason });
      toast.success(done.status === "APPLIED" ? "MRP changed." : `The new MRP starts on ${formatDate(v.effectiveFrom)}.`);
      setMrp("");
      setPtr("");
      setReason("");
    } catch (e) {
      const field = isApiError(e) ? e.problem.field : undefined;
      const message = problemMessage(e, "Couldn't change the MRP. Try again.");
      if (field === "mrp" || field === "ptr" || field === "effectiveFrom" || field === "reason") setErrors({ [field]: message });
      else setError(message);
    }
  };

  // A change of this batch, or one that reached every batch of the medicine.
  const list = (revisions.data?.items ?? []).filter((r) => !r.batchNo || r.batchNo === batch.batchNo);
  if (!canRevise && list.length === 0) return null;
  return (
    <Card className="flex flex-col gap-3" data-testid="mrp-card">
      <div>
        <h2 className="text-[13.5px] font-medium text-ink">MRP change</h2>
        <p className="text-[12.5px] text-ink-3">When the manufacturer changes the price. It applies in every branch, to the stock you already have. Bills already made don&rsquo;t change.</p>
      </div>
      {canRevise && (
        <div className="flex flex-col items-start gap-3">
          <Segmented
            aria-label="Which batches"
            value={scope}
            onValueChange={(v) => setScope(v as "batch" | "all")}
            options={[
              { value: "batch", label: "This batch" },
              { value: "all", label: "All batches with a higher MRP" },
            ]}
          />
          <div className="grid w-full gap-3 sm:grid-cols-3">
            <Field label="New MRP (₹)" error={errors.mrp} required>
              <Input inputMode="decimal" value={mrp} onChange={(e) => setMrp(e.target.value)} data-testid="mrp-new" />
            </Field>
            <Field label="New PTR (₹)" error={errors.ptr} hint="Leave empty to keep it.">
              <Input inputMode="decimal" value={ptr} onChange={(e) => setPtr(e.target.value)} data-testid="mrp-ptr" />
            </Field>
            <Field label="From" error={errors.effectiveFrom} required>
              <DatePicker value={from} onChange={setFrom} min={indiaToday()} />
            </Field>
          </div>
          <Field label="Reason" error={errors.reason} className="w-full max-w-[560px]" required>
            <Textarea rows={2} maxLength={200} value={reason} onChange={(e) => setReason(e.target.value)} placeholder="Price list or letter from the company" data-testid="mrp-reason" />
          </Field>
          {error && (
            <Callout tone="critical" className="w-full max-w-[560px]">
              {error}
            </Callout>
          )}
          <Button variant="outline" size="sm" onClick={() => void save()} disabled={create.isPending} data-testid="mrp-save">
            Change MRP
          </Button>
        </div>
      )}
      {list.length > 0 && (
        <ul className="divide-y divide-line border-t border-line" data-testid="mrp-list">
          {list.map((r) => (
            <Revision
              key={r.id}
              revision={r}
              onCancel={
                canRevise && r.status === "SCHEDULED"
                  ? () => cancel.mutate(r.id ?? "", { onSuccess: () => toast.success("Planned change cancelled."), onError: (e) => toast.error(problemMessage(e, "Couldn't cancel it. Try again.")) })
                  : undefined
              }
            />
          ))}
        </ul>
      )}
    </Card>
  );
}

function Revision({ revision: r, onCancel }: { revision: MrpRevision; onCancel?: () => void }) {
  const relabel = (r.lines ?? []).filter((l) => l.changed && /[1-9]/.test(l.qtyOnHand ?? ""));
  const skipped = (r.lines ?? []).filter((l) => !l.changed);
  return (
    <li className="flex flex-col gap-1 py-2.5 text-[13px]">
      <span className="flex flex-wrap items-center gap-2">
        <span className="font-medium tabular-nums text-ink">{formatMoney(r.newMrp)}</span>
        <span className="text-ink-3">from {formatDate(r.effectiveFrom)}</span>
        <span className="text-ink-3">{r.batchNo ? `Batch ${r.batchNo}` : "All batches"}</span>
        <Badge tint={r.status === "APPLIED" ? "green" : "slate"}>{r.status === "APPLIED" ? "Done" : r.status === "SCHEDULED" ? "Planned" : "Cancelled"}</Badge>
        {onCancel && (
          <Button variant="ghost" size="sm" onClick={onCancel} data-testid="mrp-cancel">
            Cancel this change
          </Button>
        )}
      </span>
      <span className="text-ink-3">{[r.reason, r.createdByName].filter(Boolean).join(" · ")}</span>
      {relabel.length > 0 && (
        <span className="text-ink-2" data-testid="mrp-relabel">
          Packs to relabel: {relabel.map((l) => `${l.branchName}, batch ${l.batchNo}, ${formatQty(l.qtyOnHand)} (was ${formatMoney(l.oldMrp)})`).join("; ")}. Keep the printed MRP readable under any new label.
        </span>
      )}
      {skipped.length > 0 && <span className="text-ink-3">Not changed: {skipped.map((l) => `${l.branchName}, batch ${l.batchNo}`).join("; ")}.</span>}
    </li>
  );
}
