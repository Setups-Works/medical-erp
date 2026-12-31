import { formatMoney } from "@marunthagam/ui";
import { toast } from "sonner";
import type { Tender } from "./payment";

/** A bill thrown away after its customer paid online: the money is still in Razorpay, so say where. */
export function warnPaid(tender: Tender) {
  if (tender.paid) toast.warning(`${formatMoney(tender.paid)} was paid online (${tender.reference}) and is on no bill. Refund it in Razorpay, or put that number on the new bill.`, { duration: Infinity });
}
