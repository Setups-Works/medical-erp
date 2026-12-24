"use client";

import { useRouter, useSearchParams } from "next/navigation";
import { useEffect } from "react";
import { Callout, ReportPage } from "@marunthagam/ui";
import { usePermissions } from "@/hooks/usePermissions";
import { PAYMENT_MANAGE } from "../utils";
import { RecordPaymentDialog } from "./RecordPaymentDialog";

/**
 * Purchase payment (/finance/payments/new?type=supplier, ACC-02): the entry point that opens the supplier payment form
 * directly (from a purchase bill, a supplier's outstanding or a shortcut). It is the same form as "Record payment" on
 * Supplier payments, with its allocation, cheque details and post-dated cheque tracking; nothing is duplicated. `supplier`
 * presets the supplier. type=customer goes to Customer receipts, the money-in twin. Closing the form returns to the
 * payment list (of that supplier when one was chosen). Needs payment.supplier.manage; the API checks every call.
 */
export function NewPaymentScreen() {
  const params = useSearchParams();
  const router = useRouter();
  const permissions = usePermissions();
  const type = params.get("type") ?? "supplier";
  const supplierId = params.get("supplier") ?? "";
  const canManage = permissions.has(PAYMENT_MANAGE);
  const denied = !permissions.isPending && !permissions.isError && !canManage;
  const back = supplierId ? `/finance/payments/?supplier=${encodeURIComponent(supplierId)}` : "/finance/payments/";

  useEffect(() => {
    if (type === "customer") router.replace("/finance/receipts/");
  }, [type, router]);

  if (type !== "supplier" && type !== "customer") {
    return (
      <ReportPage eyebrow="Finance" title="Record a payment">
        <Callout tone="warning">Choose what to record: a payment to a supplier or a receipt from a customer.</Callout>
      </ReportPage>
    );
  }
  if (denied) {
    return (
      <ReportPage eyebrow="Finance" title="Record a payment">
        <Callout tone="warning">You don&rsquo;t have permission to record payments. Ask the business owner if you need it.</Callout>
      </ReportPage>
    );
  }
  return (
    <ReportPage eyebrow="Finance" title="Record a supplier payment" description="Money paid to a supplier, against the bills it settles or kept on account.">
      {type === "supplier" && canManage && <RecordPaymentDialog open onOpenChange={(o) => !o && router.push(back)} initialSupplierId={supplierId || undefined} />}
    </ReportPage>
  );
}
