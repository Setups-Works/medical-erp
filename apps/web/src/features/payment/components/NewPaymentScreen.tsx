"use client";

import { useRouter, useSearchParams } from "next/navigation";
import { Button, Callout, ReportPage, Skeleton } from "@marunthagam/ui";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { CUSTOMER_RECEIPT, SUPPLIER_PAYMENT } from "../money";
import { usePaymentOptions } from "../queries";
import { useReceiptOptions } from "../receiptQueries";
import { RECEIPT_MANAGE } from "../receiptUtils";
import { PAYMENT_MANAGE } from "../utils";
import { MoneyScreen } from "./MoneyScreen";

/**
 * Record a payment (/finance/payments/new, ACC-02): type=supplier pays a supplier, type=customer takes a customer's receipt.
 * `supplier` / `customer` chooses the party already. Leaving or recording goes to that list (of that party when one was
 * given). Needs payment.supplier.manage or payment.customer.manage; the API checks every call.
 */
export function NewPaymentScreen() {
  const params = useSearchParams();
  const router = useRouter();
  const permissions = usePermissions();
  const type = params.get("type") ?? "supplier";
  const supplier = type === "supplier";
  const known = supplier || type === "customer";
  const partyId = (known && params.get(type)) || undefined;
  const allowed = permissions.has(supplier ? PAYMENT_MANAGE : RECEIPT_MANAGE);
  const paymentOptions = usePaymentOptions(supplier && allowed);
  const receiptOptions = useReceiptOptions(type === "customer" && allowed);
  const options = supplier ? paymentOptions : receiptOptions;

  const list = supplier ? "/finance/payments/" : "/finance/receipts/?type=collection";
  const back = () => router.push(partyId ? `${list}${supplier ? "?" : "&"}${type}=${encodeURIComponent(partyId)}` : list);

  if (known && allowed && options.data) {
    return <MoneyScreen key={type} spec={supplier ? SUPPLIER_PAYMENT : CUSTOMER_RECEIPT} options={options.data} initialPartyId={partyId} onLeave={back} onRecorded={back} />;
  }
  return (
    <ReportPage eyebrow="Finance" title="Record a payment">
      {!known ? (
        <Callout tone="warning">Choose what to record: a payment to a supplier or a receipt from a customer.</Callout>
      ) : !permissions.isPending && !allowed ? (
        <Callout tone="warning">You don&rsquo;t have permission to record payments. Ask the business owner if you need it.</Callout>
      ) : options.isError ? (
        <Callout tone="critical" action={<Button variant="outline" size="sm" onClick={() => void options.refetch()}>Try again</Button>}>{problemMessage(options.error, "Couldn't load the form.")}</Callout>
      ) : (
        <Skeleton className="h-64" />
      )}
    </ReportPage>
  );
}
