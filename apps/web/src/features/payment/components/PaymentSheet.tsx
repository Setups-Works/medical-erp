"use client";

import { useState } from "react";
import { toast } from "sonner";
import { isApiError, type SupplierPaymentDetail } from "@marunthagam/api-client";
import { Button, Callout, ConfirmDialog, Sheet, Skeleton, formatDate, formatMoney } from "@marunthagam/ui";
import { formatDateTime } from "@/features/reports/utils";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { useClearPayment, useSupplierPayment } from "../queries";
import { PAYMENT_MANAGE, paymentProblem } from "../utils";
import { PaymentStatusBadge } from "./PaymentStatusBadge";
import { ReversePaymentDialog } from "./ReversePaymentDialog";

/** The drawer of one payment: its facts, the bills it settled, who recorded it, and Mark cleared / Reverse (manage only). */
export function PaymentSheet({ id, onClose }: { id: string | null; onClose: () => void }) {
  return (
    <Sheet open={id !== null} onOpenChange={(open) => !open && onClose()} title="Supplier payment" description="Amount, bills settled and where the cheque stands.">
      {id && <Body id={id} />}
    </Sheet>
  );
}

function Body({ id }: { id: string }) {
  const detail = useSupplierPayment(id);
  const permissions = usePermissions();
  const clear = useClearPayment();
  const [clearing, setClearing] = useState(false);
  const [reversing, setReversing] = useState(false);
  const [error, setError] = useState<string | null>(null);

  if (detail.isError) {
    return (
      <Callout tone="critical" action={<Button variant="outline" size="sm" onClick={() => void detail.refetch()}>Try again</Button>}>
        {problemMessage(detail.error, "Couldn't load this payment.")}
      </Callout>
    );
  }
  if (detail.isPending) return <Skeleton className="h-48" aria-busy="true" />;

  const p: SupplierPaymentDetail = detail.data;
  const canManage = permissions.has(PAYMENT_MANAGE);
  const version = p.version ?? 0;
  const canClear = canManage && p.status === "RECORDED" && Boolean(p.chequeNo);
  const canReverse = canManage && p.status !== "REVERSED";
  const message = (e: unknown, fallback: string) => (isApiError(e) ? (paymentProblem(e.code, e.detail) ?? problemMessage(e, fallback)) : problemMessage(e, fallback));
  const reload = () => {
    setError(null);
    void detail.refetch();
  };
  const runClear = async () => {
    setError(null);
    try {
      await clear.mutateAsync({ id, version });
      setClearing(false);
      toast.success(`The cheque of ${p.docNo} is marked cleared.`);
    } catch (e) {
      setClearing(false);
      setError(message(e, "Couldn't mark the cheque cleared."));
    }
  };

  return (
    <div className="flex flex-col gap-4" data-testid="payment-drawer">
      <div className="flex flex-wrap items-center gap-2">
        <span className="font-mono text-[15px] font-medium text-ink" data-testid="payment-docno">{p.docNo}</span>
        <PaymentStatusBadge payment={p} />
      </div>
      {error && (
        <Callout tone="critical" action={<Button variant="outline" size="sm" onClick={reload}>Reload</Button>}>
          {error}
        </Callout>
      )}
      {p.pendingClearance && (
        <Callout tone="info" title="Pending clearance">
          This is a post-dated cheque dated {formatDate(p.chequeDate)}. It still counts as paid from the payment date; mark it cleared when the bank pays it.
        </Callout>
      )}
      {p.status === "REVERSED" && (
        <Callout tone="warning" title="Reversed">
          {p.reversalReason} ({formatDateTime(p.reversedAt)}). It no longer counts on the supplier&rsquo;s ledger or outstanding.
        </Callout>
      )}
      <dl className="grid grid-cols-2 gap-x-4 gap-y-3 text-[13px]">
        <Fact label="Supplier" value={p.supplierName} />
        <Fact label="Branch" value={p.branchName} />
        <Fact label="Payment date" value={formatDate(p.paymentDate)} />
        <Fact label="Paid by" value={p.modeLabel} />
        <Fact label="Amount" value={formatMoney(p.amount)} />
        <Fact label="On account" value={formatMoney(p.onAccount)} hint={`${formatMoney(p.allocated)} settled bills`} />
        {p.reference && (
          <div className="col-span-2">
            <Fact label="Reference" value={p.reference} />
          </div>
        )}
        {p.chequeNo && (
          <div className="col-span-2" data-testid="payment-cheque-facts">
            <Fact label="Cheque" value={`${p.chequeNo} · ${p.chequeBank} · dated ${formatDate(p.chequeDate)}`} hint={p.clearedAt ? `Cleared ${formatDateTime(p.clearedAt)}` : undefined} />
          </div>
        )}
        <Fact label="Recorded by" value={p.createdByName} hint={formatDateTime(p.createdAt)} />
      </dl>
      <div className="flex flex-col gap-2">
        <h3 className="text-[13px] font-medium text-ink">Bills settled</h3>
        {(p.allocations ?? []).length === 0 ? (
          <p className="text-[12.5px] text-ink-3">None. The whole amount is on account and clears the oldest bills.</p>
        ) : (
          <ul className="flex flex-col divide-y divide-line rounded-tile shadow-[inset_0_0_0_1px_var(--line)]" data-testid="payment-allocations">
            {(p.allocations ?? []).map((a) => (
              <li key={a.invoiceId} className="flex items-center justify-between gap-3 px-3 py-2.5 text-[13px]">
                <span className="min-w-0">
                  <span className="font-mono text-ink">{a.docNo ?? "A bill that is no longer posted"}</span>
                  {a.docDate && <span className="text-ink-3"> · {formatDate(a.docDate)}</span>}
                </span>
                <span className="shrink-0 font-medium tabular-nums text-ink">{formatMoney(a.amount)}</span>
              </li>
            ))}
          </ul>
        )}
      </div>
      {(canClear || canReverse) && (
        <div className="flex flex-wrap justify-end gap-2" data-testid="payment-actions">
          {canClear && <Button variant="outline" onClick={() => setClearing(true)} data-testid="payment-clear">Mark cleared</Button>}
          {canReverse && <Button variant="outline" onClick={() => setReversing(true)} data-testid="payment-reverse">Reverse</Button>}
        </div>
      )}
      <ConfirmDialog
        open={clearing}
        onOpenChange={setClearing}
        title="Mark this cheque as cleared?"
        description="Do this when the bank has paid the cheque. It can't be marked back."
        confirmLabel="Mark cleared"
        pending={clear.isPending}
        onConfirm={() => void runClear()}
      />
      {reversing && <ReversePaymentDialog id={id} version={version} docNo={p.docNo ?? ""} amount={p.amount ?? "0"} onClose={() => setReversing(false)} onFailed={(m) => { setReversing(false); setError(m); }} />}
    </div>
  );
}

function Fact({ label, value, hint }: { label: string; value?: string; hint?: string }) {
  return (
    <div className="min-w-0">
      <dt className="text-ink-4">{label}</dt>
      <dd className="break-words text-ink">{value || "—"}</dd>
      {hint && <dd className="text-[12px] text-ink-3">{hint}</dd>}
    </div>
  );
}
