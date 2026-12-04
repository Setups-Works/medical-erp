"use client";

import { NotBuiltPage } from "./NotBuiltPage";

/** Purchase verification (/purchase/verification, PUR-14): an information page until purchase invoices and receiving exist. */
export function PurchaseVerificationScreen() {
  return (
    <NotBuiltPage
      testId="purchase-verification"
      title="Purchase verification"
      description="Check a supplier's bill against what you ordered and what arrived, before it is posted."
      willDo={[
        "Compare the supplier's bill with your purchase order and the goods received note: quantity, batch and rate.",
        "Show every mismatch (for example a short delivery, a different batch or a changed rate) before the bill is posted.",
        "Let you accept the bill as it is or correct it first, so the stock and what you owe the supplier stay right.",
      ]}
      needs="Checking a bill needs purchase invoice entry, and receiving goods against purchase orders. Neither is available yet, so there is nothing to verify."
    />
  );
}
