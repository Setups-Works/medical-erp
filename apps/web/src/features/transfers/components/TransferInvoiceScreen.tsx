"use client";

import Link from "next/link";
import { useSearchParams } from "next/navigation";
import { useEffect, useState } from "react";
import { toast } from "sonner";
import { Button, Callout, ConfirmDialog, Field, PageHeader, Skeleton, Textarea } from "@marunthagam/ui";
import { transferReasonForm } from "@marunthagam/validation";
import { printBill } from "@/features/sales/desktopPrint";
import { problemMessage } from "@/lib/problem";
import { useCancelTransferInvoice, useTransferInvoice } from "../queries";
import { TransferInvoiceSheet } from "./TransferInvoiceSheet";

/** The three copies a tax invoice for goods is made in (CGST Rule 48). */
const COPIES = ["Original for recipient", "Duplicate for transporter", "Triplicate for supplier"];

/**
 * The tax invoice of a transfer between two GSTINs (/inventory/transfers/invoice?id=, INV-08): the paper in three copies, Print, and
 * Cancel while the goods are in transit and the month hasn't passed (the API says when). Needs inventory.transfer.view.
 */
export function TransferInvoiceScreen() {
  const id = useSearchParams().get("id") ?? "";
  const q = useTransferInvoice(id);
  const cancel = useCancelTransferInvoice();
  const [asking, setAsking] = useState(false);
  const [reason, setReason] = useState("");
  const [reasonError, setReasonError] = useState<string | undefined>();
  useEffect(() => () => document.body.removeAttribute("data-print-invoice"), []);
  const v = q.data;
  const doPrint = () => {
    document.body.setAttribute("data-print-invoice", "a4");
    void printBill().finally(() => document.body.removeAttribute("data-print-invoice"));
  };
  const doCancel = () => {
    const check = transferReasonForm.safeParse({ reason });
    if (!check.success) return setReasonError(check.error.issues[0]?.message);
    cancel.mutate({ id, reason: check.data.reason }, { onSuccess: () => { toast.success("Tax invoice cancelled."); setAsking(false); }, onError: (e) => setReasonError(problemMessage(e, "Couldn’t cancel the invoice.")) });
  };
  const eyebrow = (
    <>
      Inventory /{" "}
      <Link href="/inventory/transfers/" className="hover:text-ink">
        Stock transfers
      </Link>
    </>
  );
  return (
    <div className="flex flex-col gap-5" data-testid="tti-screen">
      <div className="print-controls flex flex-col gap-5">
        <PageHeader
          eyebrow={eyebrow}
          title={v ? `Tax invoice ${v.docNo}` : "Transfer tax invoice"}
          description="For stock sent to a branch with another GSTIN. It prints in three copies: recipient, transporter and supplier."
          className="mb-0"
          actions={
            v && (
              <>
                {v.canCancel && (
                  <Button variant="outline" onClick={() => { setReason(""); setReasonError(undefined); setAsking(true); }} data-testid="tti-cancel">
                    Cancel invoice
                  </Button>
                )}
                <Button onClick={doPrint} data-testid="tti-print">
                  Print
                </Button>
              </>
            )
          }
        />
        {!id ? (
          <Callout tone="critical">Open the invoice from its stock transfer.</Callout>
        ) : q.isError ? (
          <Callout tone="critical" data-testid="tti-error">{problemMessage(q.error, "Couldn’t load the tax invoice.")}</Callout>
        ) : !v ? (
          <Skeleton className="h-64" />
        ) : v.status === "CANCELLED" ? (
          <Callout tone="warning" data-testid="tti-cancelled">{`Cancelled: ${v.cancelReason}`}</Callout>
        ) : null}
      </div>
      {v && (
        <div className="overflow-x-auto">
          <div className="invoice-print inline-block min-w-full">
            {COPIES.map((copy, i) => (
              <div key={copy} className={i > 0 ? "hidden break-before-page print:block" : undefined}>
                <TransferInvoiceSheet invoice={v} copy={copy} />
              </div>
            ))}
          </div>
        </div>
      )}
      <ConfirmDialog
        open={asking}
        onOpenChange={setAsking}
        title={`Cancel ${v?.docNo ?? "the invoice"}?`}
        description={
          <span className="flex flex-col gap-2">
            <span>The books of both branches are reversed. The number stays used.</span>
            <Field label="Reason" error={reasonError}>
              <Textarea rows={2} value={reason} onChange={(e) => setReason(e.target.value)} data-testid="tti-reason" />
            </Field>
          </span>
        }
        confirmLabel="Cancel invoice"
        pending={cancel.isPending}
        onConfirm={doCancel}
      />
    </div>
  );
}
