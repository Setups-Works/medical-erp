"use client";

import Link from "next/link";
import { useSearchParams } from "next/navigation";
import { Callout, Skeleton } from "@marunthagam/ui";
import { useInvoiceDraft } from "../queries";
import { SALES_INVOICES_HREF, salesInvoiceErrorMessage } from "../utils";
import { InvoiceBillingScreen } from "./InvoiceBillingScreen";

/** The invoice form, empty or on the draft named by ?draft=. */
export function InvoiceFormRoute({ wholesale = false }: { wholesale?: boolean }) {
  const id = useSearchParams().get("draft") ?? "";
  const draft = useInvoiceDraft(id);
  if (id && draft.isError) {
    return (
      <Callout tone="critical" data-testid="draft-missing">
        {salesInvoiceErrorMessage(draft.error, "Couldn't open this draft.")} <Link href={SALES_INVOICES_HREF} className="underline underline-offset-2">Back to sales invoices</Link>
      </Callout>
    );
  }
  if (id && !draft.data) return <Skeleton className="h-64" />;
  return <InvoiceBillingScreen key={id} wholesale={wholesale} draft={draft.data} />;
}
