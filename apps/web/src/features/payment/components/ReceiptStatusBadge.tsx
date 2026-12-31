import type { CustomerReceiptSummaryRow } from "@marunthagam/api-client";
import { Badge } from "@marunthagam/ui";
import { receiptStatus } from "../receiptUtils";

/** A status in words and colour (never colour alone). */
export function ReceiptStatusBadge({ receipt }: { receipt: Pick<CustomerReceiptSummaryRow, "status" | "pendingClearance"> }) {
  const s = receiptStatus(receipt);
  return <Badge tint={s.tint}>{s.label}</Badge>;
}
