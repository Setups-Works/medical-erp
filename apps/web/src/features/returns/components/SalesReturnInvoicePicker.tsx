"use client";

import { useState } from "react";
import { formatDate, formatMoney } from "@marunthagam/ui";
import { searchTerm } from "@/features/catalog/utils";
import { GrnPicker } from "@/features/purchase/components/GrnPicker";
import { useDebouncedValue } from "@/hooks/useDebouncedValue";
import { problemMessage } from "@/lib/problem";
import { useReturnableInvoices } from "../salesReturnQueries";
import { customerLabel } from "../salesReturnUtils";

export const NO_INVOICES_YET = "No posted sales invoices yet. Invoices appear once counter billing is live.";

/**
 * Step 1 of a new sales return: find the posted invoice the goods came from. Blank lists the latest posted invoices,
 * 2+ letters search by invoice number or customer. Search and keys come from GrnPicker (down moves into the results,
 * Enter picks the first).
 */
export function SalesReturnInvoicePicker({ onPick }: { onPick: (invoiceId: string) => void }) {
  const [text, setText] = useState("");
  const q = searchTerm(useDebouncedValue(text));
  const invoices = useReturnableInvoices(q, undefined);
  const items = invoices.data?.items;
  const showBranch = new Set(items?.map((i) => i.branchId)).size > 1;
  return (
    <GrnPicker
      label="Invoice"
      hint="Search by invoice number or customer name."
      placeholder="Search a posted sales invoice"
      testId="srn-invoice-picker"
      text={text}
      onTextChange={setText}
      hits={items?.map((i) => ({
        id: i.id ?? "",
        title: i.docNo ?? "",
        detail: [customerLabel(i.customerName), i.docDate ? formatDate(i.docDate) : null, i.grandTotal ? formatMoney(i.grandTotal) : null, showBranch ? i.branchName : null].filter(Boolean).join(" · "),
      }))}
      searching={invoices.isFetching}
      active
      error={invoices.isError ? problemMessage(invoices.error, "Couldn't search the invoices.") : null}
      emptyText={q ? "No posted sales invoice matches." : NO_INVOICES_YET}
      onPick={onPick}
      required
    />
  );
}
