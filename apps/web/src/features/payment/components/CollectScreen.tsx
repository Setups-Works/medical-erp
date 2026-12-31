"use client";

import { useRouter, useSearchParams } from "next/navigation";
import { useState } from "react";
import { toast } from "sonner";
import { Button, Callout, ReportPage, Skeleton } from "@marunthagam/ui";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { COLLECT, receiptShareText, whatsappHref } from "../collect";
import { COLLECTION, OWN_COLLECTION } from "../money";
import { useCustomerReceipt, useReceiptOptions } from "../receiptQueries";
import { RECEIPT_MANAGE } from "../receiptUtils";
import { CustomerReceiptsScreen } from "./CustomerReceiptsScreen";
import { MoneyScreen } from "./MoneyScreen";

const HREF = "/wholesale/collect/";
const PAGE = { eyebrow: "Wholesale", title: "Collect payments", description: "Take a retailer’s payment against their invoices and share the receipt." };

/**
 * Collect payments (MOB-03): the receipts already taken, "Collect payment" (`?new=1`) to take one, and the receipt to share
 * afterwards or from the list (`?receipt=id`). The same /customer-receipts API as the office. A field login
 * (payment.collection.record) sees only its own salesman's customers and its own receipts; the API enforces it.
 */
export function CollectScreen() {
  const router = useRouter();
  const params = useSearchParams();
  const permissions = usePermissions();
  const allowed = permissions.has(COLLECT);
  const options = useReceiptOptions(allowed);
  const receiptId = params.get("receipt");
  const collecting = params.get("new") !== null;
  const toNew = () => router.push(`${HREF}?new=1`);

  if ((!receiptId && !collecting) || (!permissions.isPending && !allowed)) {
    return <CustomerReceiptsScreen collect={{ onNew: toNew, onOpen: (id) => router.push(`${HREF}?receipt=${encodeURIComponent(id)}`) }} />;
  }
  if (collecting && !receiptId && options.data) {
    return (
      <MoneyScreen
        spec={permissions.has(RECEIPT_MANAGE) ? COLLECTION : OWN_COLLECTION}
        options={options.data}
        onLeave={() => router.push(HREF)}
        onRecorded={({ id }) => router.replace(`${HREF}?receipt=${encodeURIComponent(id)}`)}
      />
    );
  }
  return (
    <ReportPage {...PAGE}>
      <div className="mx-auto w-full max-w-[560px]">
        {options.isError ? (
          <Callout tone="critical" action={<Button variant="outline" size="sm" onClick={() => void options.refetch()}>Try again</Button>}>{problemMessage(options.error, "Couldn’t load the collection form.")}</Callout>
        ) : receiptId && options.data ? (
          <Receipt id={receiptId} businessName={options.data.businessName} onDone={() => router.push(HREF)} onNext={toNew} />
        ) : (
          <Skeleton className="h-48" />
        )}
      </div>
    </ReportPage>
  );
}

/** The recorded receipt and how to send it: the phone's share sheet, else copy or WhatsApp. */
function Receipt({ id, businessName, onDone, onNext }: { id: string; businessName?: string; onDone: () => void; onNext: () => void }) {
  const q = useCustomerReceipt(id);
  const [fallback, setFallback] = useState(false);
  if (q.isError) return <Callout tone="critical" action={<Button variant="outline" size="sm" onClick={() => void q.refetch()}>Try again</Button>}>{problemMessage(q.error, "Couldn’t open this receipt.")}</Callout>;
  if (!q.data) return <Skeleton className="h-48" />;
  const text = receiptShareText(q.data, businessName);
  const share = async () => {
    if (!navigator.share) return setFallback(true);
    try {
      await navigator.share({ title: `Receipt ${q.data.docNo ?? ""}`, text });
    } catch (e) {
      // Closing the share sheet is not a failure.
      if (!(e instanceof DOMException && e.name === "AbortError")) setFallback(true);
    }
  };
  const copy = () => navigator.clipboard.writeText(text).then(() => toast.success("Receipt copied."), () => toast.error("Couldn’t copy. Select the text and copy it."));
  return (
    <div className="flex flex-col gap-4" data-testid="collect-receipt">
      <pre className="whitespace-pre-wrap break-words rounded-card border border-line p-3 font-sans text-[13px] text-ink" data-testid="collect-receipt-text">{text}</pre>
      {fallback && (
        <div className="flex flex-wrap gap-2" data-testid="collect-share-fallback">
          <Button variant="outline" onClick={() => void copy()} data-testid="collect-copy">Copy</Button>
          <a href={whatsappHref(text)} target="_blank" rel="noopener noreferrer" className="self-center text-[13px] text-ink underline underline-offset-4">Send on WhatsApp</a>
        </div>
      )}
      <div className="flex flex-col-reverse gap-2 sm:flex-row sm:justify-end">
        <Button variant="ghost" onClick={onDone} data-testid="collect-done">All receipts</Button>
        <Button variant="outline" onClick={onNext} data-testid="collect-next">Next collection</Button>
        <Button onClick={() => void share()} autoFocus data-testid="collect-share">Share receipt</Button>
      </div>
    </div>
  );
}
