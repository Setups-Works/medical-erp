"use client";

import Link from "next/link";
import { useSearchParams } from "next/navigation";
import { useState } from "react";
import type { ReturnableInvoiceDetail, SalesReturnDetail } from "@marunthagam/api-client";
import { Button, Callout, Card, PageHeader, Skeleton } from "@marunthagam/ui";
import { usePermissions } from "@/hooks/usePermissions";
import { useReturnableInvoice, useSalesReturn, useSalesReturnOptions } from "../salesReturnQueries";
import { NEW_SALES_RETURN_HREF, NO_BILL_RETURN_HREF, SALES_RETURNS_HREF, SALES_RETURN_MANAGE_PERMISSION, canEditReturn, salesReturnErrorMessage, salesReturnHref } from "../salesReturnUtils";
import { NewSalesReturnForm } from "./NewSalesReturnForm";
import { NoBillReturnForm } from "./NoBillReturnForm";
import { SalesReturnInvoicePicker } from "./SalesReturnInvoicePicker";

const header = (
  <>
    Sales /{" "}
    <Link href={SALES_RETURNS_HREF} className="hover:text-ink">
      Sales returns
    </Link>{" "}
    / New
  </>
);

/**
 * Create sales return (/sales/returns/new, RET-01, POS-12): pick a posted invoice, say how much of each line comes back,
 * why, and whether it goes back on the shelf. It saves a draft: stock and the credit note wait until it is
 * posted from its details. Needs returns.sales.manage; the API checks everything again. `?exchange=1` is the same form for
 * an exchange (POS-12), `?edit=<id>` on a saved draft,
 * `?nobill=1` a return without the bill (RET-09), only while the shop allows it.
 */
export function NewSalesReturnScreen() {
  const permissions = usePermissions();
  const canManage = permissions.has(SALES_RETURN_MANAGE_PERMISSION);
  const options = useSalesReturnOptions(canManage);
  // Opened from an invoice ("Cancel invoice"), the invoice is already chosen.
  const params = useSearchParams();
  const fromInvoice = params.get("invoice");
  const exchange = params.has("exchange");
  const editId = params.get("edit");
  const editing = useSalesReturn(canManage ? editId : null);
  const [picked, setInvoiceId] = useState<string | null>(fromInvoice);
  const invoiceId = editId ? (editing.data && canEditReturn(editing.data) ? (editing.data.invoice?.id ?? null) : null) : picked;
  const detail = useReturnableInvoice(invoiceId);
  const [opened, setOpened] = useState<{ editing: SalesReturnDetail; detail: ReturnableInvoiceDetail } | null>(null);

  if (!permissions.isPending && !permissions.isError && !canManage) {
    return (
      <div data-testid="srn-denied">
        <Callout tone="warning">You don&rsquo;t have permission to make sales returns. Ask the business owner if you need it.</Callout>
      </div>
    );
  }
  if (options.isError) {
    return (
      <Callout
        tone="critical"
        action={
          <Button variant="outline" size="sm" onClick={() => void options.refetch()}>
            Try again
          </Button>
        }
      >
        {salesReturnErrorMessage(options.error, "Couldn't open the new return form.")}
      </Callout>
    );
  }
  if (!options.data) return <Skeleton className="h-64" />;

  if (editId) {
    const problem = opened ? null : editing.isError ? editing : detail.isError ? detail : null;
    if (problem) {
      return (
        <Callout tone="critical" action={<Button variant="outline" size="sm" onClick={() => void problem.refetch()}>Try again</Button>}>
          {salesReturnErrorMessage(problem.error, "Couldn't open this return.")}
        </Callout>
      );
    }
    if (!opened && editing.data && !canEditReturn(editing.data)) {
      return (
        <Callout tone="warning" action={<Link href={salesReturnHref(editId)} className="text-[13px] font-medium underline">Open the return</Link>}>
          <span data-testid="srn-edit-closed">{editing.data.returnNo} is no longer a draft, so it can&rsquo;t be changed.</span>
        </Callout>
      );
    }
    // The form keeps the version it was opened on: a refetch must neither drop what was typed nor save over someone else.
    if (opened?.editing.id === editId) return <NewSalesReturnForm key={editId} editing={opened.editing} options={options.data} detail={opened.detail} onChangeInvoice={() => undefined} />;
    if (editing.data && detail.data && !editing.isFetching && !detail.isFetching) setOpened({ editing: editing.data, detail: detail.data });
    return <Skeleton className="h-64" />;
  }

  if (params.has("nobill")) {
    if (options.data.noBillAllowed) return <NoBillReturnForm options={options.data} />;
    return (
      <Callout tone="warning" action={<Link href={NEW_SALES_RETURN_HREF} className="text-[13px] font-medium underline">Find the bill</Link>}>
        <span data-testid="srn-nobill-off">Your shop doesn&rsquo;t take medicines back without the bill. The owner can turn it on in Settings, under Returns and claims.</span>
      </Callout>
    );
  }

  if (invoiceId && detail.data) return <NewSalesReturnForm key={invoiceId} options={options.data} detail={detail.data} exchange={exchange} onChangeInvoice={() => setInvoiceId(null)} />;

  return (
    <div className="flex flex-col gap-5" data-testid="srn-step-invoice">
      <PageHeader eyebrow={header} title={exchange ? "Exchange goods" : "Create sales return"} description={exchange ? "Choose the posted invoice the goods came from. Once the return is posted, its value pays for the new bill." : "Choose the posted invoice the goods came from. This saves a draft: stock and the credit note do not change yet."} className="mb-0" />
      <Card className="flex flex-col gap-4">
        <h2 className="text-[13.5px] font-medium text-ink">Step 1. Find the invoice</h2>
        {invoiceId && detail.isError ? (
          <Callout
            tone="critical"
            action={
              <div className="flex gap-2">
                <Button variant="outline" size="sm" onClick={() => void detail.refetch()}>
                  Try again
                </Button>
                <Button variant="outline" size="sm" onClick={() => setInvoiceId(null)}>
                  Choose another
                </Button>
              </div>
            }
          >
            <span data-testid="srn-invoice-error">{salesReturnErrorMessage(detail.error, "Couldn't open this invoice.")}</span>
          </Callout>
        ) : invoiceId ? (
          <Skeleton className="h-24" />
        ) : (
          <SalesReturnInvoicePicker onPick={setInvoiceId} />
        )}
      </Card>
      <p className="text-[12.5px] text-ink-3" data-testid="srn-nobill-note">
        {options.data.noBillAllowed ? (
          <>
            No bill?{" "}
            <Link href={NO_BILL_RETURN_HREF} className="text-ink underline" data-testid="srn-nobill">
              Return without the bill
            </Link>
          </>
        ) : (
          "Your shop doesn’t take medicines back without the bill. The owner can turn it on in Settings, under Returns and claims."
        )}
      </p>
    </div>
  );
}
