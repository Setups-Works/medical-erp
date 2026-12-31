import type { SupplierPaymentSummaryRow } from "@marunthagam/api-client";
import { Badge } from "@marunthagam/ui";
import { paymentStatus } from "../utils";

/** A status in words and colour (never colour alone). */
export function PaymentStatusBadge({ payment }: { payment: Pick<SupplierPaymentSummaryRow, "status" | "pendingClearance"> }) {
  const s = paymentStatus(payment);
  return <Badge tint={s.tint}>{s.label}</Badge>;
}
