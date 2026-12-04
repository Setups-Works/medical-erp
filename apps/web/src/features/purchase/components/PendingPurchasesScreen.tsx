"use client";

import { NotBuiltPage } from "./NotBuiltPage";

/** Pending purchases (/purchase/pending, PUR-13): an information page until receiving is linked to purchase orders. */
export function PendingPurchasesScreen() {
  return (
    <NotBuiltPage
      testId="pending-purchases"
      title="Pending purchases"
      description="Orders you have placed that have not fully arrived."
      willDo={[
        "List purchase orders that were issued but not received, or only partly received.",
        "Show, line by line, how much of each medicine is still to come.",
        "Help you chase suppliers for what is late.",
      ]}
      needs="Tracking what is pending needs goods received to be linked to purchase orders. That link does not exist yet, so there is nothing to list."
    />
  );
}
