"use client";

import { useState } from "react";
import { toast } from "sonner";
import type { ReplacementDetail } from "@marunthagam/api-client";
import { Badge, Button, Callout, Checkbox, Dialog, DialogContent, Field, Input, Sheet, Skeleton, Table, TBody, Td, Textarea, Th, THead, Tr, formatDate } from "@marunthagam/ui";
import { REPLACEMENT_REASON_DEFAULT_MAX, replacementCancelFor, replacementQty } from "@marunthagam/validation";
import { problemMessage } from "@/lib/problem";
import { useCancelReplacement, useReplacement, useReplacementInvoices, useReplacementOptions, useSupplyReplacement } from "../queries";
import { isStale, replacementError, replacementStatus } from "../utils";

type Action = "supply" | "cancel" | null;

/** One replacement in the side drawer: what was promised, what went out on which invoice, and (with manage) the two actions an open one allows. */
export function ReplacementDrawer({ id, onClose, canManage }: { id: string | null; onClose: () => void; canManage: boolean }) {
  const query = useReplacement(id);
  const [action, setAction] = useState<Action>(null);
  const r = query.data;
  const st = replacementStatus(r?.status);
  const open = r?.status === "OPEN";
  return (
    <Sheet open={id !== null} onOpenChange={(o) => !o && onClose()} title={r?.docNo ? `Replacement ${r.docNo}` : "Replacement"} description={r?.customerName}>
      {query.isError ? (
        <Callout tone="critical" action={<Button variant="outline" size="sm" onClick={() => void query.refetch()}>Try again</Button>}>{problemMessage(query.error, "Couldn’t open this replacement.")}</Callout>
      ) : !r ? (
        <Skeleton className="h-48" />
      ) : (
        <div className="flex flex-col gap-5" data-testid="rpl-drawer">
          <div className="flex flex-wrap items-center gap-2 text-[13px] text-ink-2">
            <Badge tint={st.tint}>{st.label}</Badge>
            <span>{formatDate(r.docDate ?? "")} · {r.branchName} · {r.ageDays} days old</span>
          </div>
          {r.notes && <p className="text-[13px] text-ink-2">{r.notes}</p>}
          {r.cancelReason && <Callout tone="warning">Cancelled: {r.cancelReason}</Callout>}
          <Table>
            <THead><Tr><Th>Medicine</Th><Th>Return</Th><Th className="text-right">Promised</Th><Th className="text-right">Replaced</Th><Th className="text-right">Left</Th></Tr></THead>
            <TBody>
              {(r.lines ?? []).map((l) => (
                <Tr key={l.id} data-testid="rpl-line">
                  <Td>{l.itemName}</Td><Td className="font-mono text-[12.5px]">{l.returnNo}</Td>
                  <Td className="text-right tabular-nums">{l.qtyDue}</Td><Td className="text-right tabular-nums">{l.qtyReplaced}</Td><Td className="text-right tabular-nums">{l.remaining}</Td>
                </Tr>
              ))}
            </TBody>
          </Table>
          <section className="flex flex-col gap-2">
            <h3 className="text-[13px] font-medium text-ink">Supplied on invoices</h3>
            {(r.supplies ?? []).length === 0 ? <p className="text-[13px] text-ink-3" data-testid="rpl-no-supplies">Nothing supplied yet.</p> : (
              <ul className="flex flex-col gap-1 text-[13px]" data-testid="rpl-supplies">
                {(r.supplies ?? []).map((s) => <li key={s.id}>{s.qty} × {s.itemName} on invoice <span className="font-mono">{s.invoiceNo}</span> · {formatDate(s.suppliedOn ?? "")}</li>)}
              </ul>
            )}
          </section>
          {canManage && open && (
            <div className="flex flex-wrap gap-2">
              <Button onClick={() => setAction("supply")} data-testid="rpl-supply">Record supply</Button>
              {(r.supplies ?? []).length === 0 && <Button variant="outline" onClick={() => setAction("cancel")} data-testid="rpl-cancel">Cancel replacement</Button>}
            </div>
          )}
          <ActionDialog replacement={r} action={action} onClose={() => setAction(null)} />
        </div>
      )}
    </Sheet>
  );
}

function ActionDialog({ replacement, action, onClose }: { replacement: ReplacementDetail; action: Action; onClose: () => void }) {
  return (
    <Dialog open={action !== null} onOpenChange={(o) => !o && onClose()}>
      {action === "supply" && <SupplyForm replacement={replacement} onClose={onClose} />}
      {action === "cancel" && <CancelForm replacement={replacement} onClose={onClose} />}
    </Dialog>
  );
}

function SupplyForm({ replacement, onClose }: { replacement: ReplacementDetail; onClose: () => void }) {
  const invoices = useReplacementInvoices(replacement.id ?? null, true);
  const supply = useSupplyReplacement();
  const [invoiceId, setInvoiceId] = useState("");
  const [qtys, setQtys] = useState<Record<string, string>>({});
  const [error, setError] = useState<string | null>(null);
  const [stale, setStale] = useState(false);
  const inv = (invoices.data ?? []).find((i) => i.invoiceId === invoiceId);
  const lines = (replacement.lines ?? []).filter((l) => inv?.items?.some((i) => i.itemId === l.itemId));
  const freeOf = (itemId?: string) => inv?.items?.find((i) => i.itemId === itemId)?.free;
  const errs: Record<string, string> = {};
  for (const l of lines) {
    const v = (qtys[l.id ?? ""] ?? "").trim();
    if (!v) continue;
    const left = l.remaining ?? "0";
    const res = replacementQty(left).safeParse(v);
    if (!res.success) errs[l.id ?? ""] = res.error.issues[0]?.message ?? "Check the quantity.";
  }
  const chosen = lines.filter((l) => (qtys[l.id ?? ""] ?? "").trim() !== "");
  const submit = async () => {
    setError(null);
    if (!inv) return setError("Choose the invoice the goods went out on.");
    if (chosen.length === 0) return setError("Type the quantity supplied for at least one line.");
    if (Object.keys(errs).length > 0) return setError("Check the highlighted quantities.");
    try {
      await supply.mutateAsync({ id: replacement.id ?? "", version: replacement.version ?? 0, invoiceId, lines: chosen.map((l) => ({ lineId: l.id ?? "", qty: (qtys[l.id ?? ""] ?? "").trim() })) });
      toast.success(`Supply recorded against ${replacement.docNo}.`);
      onClose();
    } catch (e) {
      setStale(isStale(e));
      setError(replacementError(e, "Couldn’t record the supply. Try again."));
    }
  };
  return (
    <DialogContent
      title={`Record supply · ${replacement.docNo}`}
      description="Pick the posted invoice the replacement goods went out on (its lines must be marked as replacement), then the quantity supplied."
      footer={stale ? <Button onClick={onClose}>Close and reload</Button> : <><Button variant="outline" onClick={onClose}>Not now</Button><Button onClick={() => void submit()} loading={supply.isPending} data-testid="rpl-supply-submit">Record supply</Button></>}
    >
      <div className="flex flex-col gap-3" data-testid="rpl-supply-form">
        {error && <Callout tone="critical">{error}</Callout>}
        {invoices.isPending ? <Skeleton className="h-16" /> : (invoices.data ?? []).length === 0 ? (
          <Callout tone="info" data-testid="rpl-no-invoices">No posted invoice of this customer has replacement quantity left for these medicines. Raise the invoice with the lines marked as replacement first.</Callout>
        ) : (
          <ul className="flex flex-col gap-1.5" data-testid="rpl-invoices">
            {(invoices.data ?? []).map((i) => (
              <li key={i.invoiceId}>
                <label className="flex cursor-pointer items-center gap-2 rounded-card border border-line p-2.5 text-[13.5px]">
                  <Checkbox checked={invoiceId === i.invoiceId} onChange={() => { setInvoiceId(i.invoiceId === invoiceId ? "" : (i.invoiceId ?? "")); setQtys({}); }} aria-label={`Invoice ${i.invoiceNo}`} data-testid="rpl-invoice-pick" />
                  <span className="font-mono">{i.invoiceNo}</span><span className="text-ink-3">{formatDate(i.invoiceDate ?? "")}</span>
                </label>
              </li>
            ))}
          </ul>
        )}
        {inv && lines.map((l) => (
          <Field key={l.id} label={`${l.itemName} · left ${l.remaining} · free on invoice ${freeOf(l.itemId)}`} error={errs[l.id ?? ""]}>
            <Input inputMode="decimal" autoComplete="off" value={qtys[l.id ?? ""] ?? ""} onChange={(e) => setQtys((c) => ({ ...c, [l.id ?? ""]: e.target.value }))} data-testid="rpl-supply-qty" />
          </Field>
        ))}
      </div>
    </DialogContent>
  );
}

function CancelForm({ replacement, onClose }: { replacement: ReplacementDetail; onClose: () => void }) {
  const options = useReplacementOptions();
  const cancel = useCancelReplacement();
  const max = options.data?.reasonMaxLength ?? REPLACEMENT_REASON_DEFAULT_MAX;
  const [reason, setReason] = useState("");
  const [error, setError] = useState<string | null>(null);
  const [stale, setStale] = useState(false);
  const parsed = replacementCancelFor(max).safeParse({ reason });
  const msg = reason !== "" || error ? (parsed.success ? undefined : parsed.error.issues[0]?.message) : undefined;
  const submit = async () => {
    setError(null);
    if (!parsed.success) return setError(parsed.error.issues[0]?.message ?? "Give a reason.");
    try {
      await cancel.mutateAsync({ id: replacement.id ?? "", version: replacement.version ?? 0, reason: reason.trim() });
      toast.success(`Replacement ${replacement.docNo} cancelled.`);
      onClose();
    } catch (e) {
      setStale(isStale(e));
      setError(replacementError(e, "Couldn’t cancel. Try again."));
    }
  };
  return (
    <DialogContent
      title={`Cancel ${replacement.docNo}?`}
      description="Only a replacement with nothing supplied can be cancelled. The returned quantity becomes free to replace or credit again. This is kept in the audit trail."
      footer={stale ? <Button onClick={onClose}>Close and reload</Button> : <><Button variant="outline" onClick={onClose}>Keep it</Button><Button variant="destructive" onClick={() => void submit()} loading={cancel.isPending} data-testid="rpl-cancel-submit">Cancel replacement</Button></>}
    >
      <div className="flex flex-col gap-3" data-testid="rpl-cancel-form">
        {error && <Callout tone="critical">{error}</Callout>}
        <Field label="Reason" error={msg} hint={`${reason.length} / ${max}`} required>
          <Textarea rows={3} autoFocus value={reason} onChange={(e) => setReason(e.target.value)} data-testid="rpl-reason" />
        </Field>
      </div>
    </DialogContent>
  );
}
