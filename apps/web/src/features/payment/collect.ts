/** Field collection (MOB-03): the words of the receipt that is shared with the retailer. Pure; money arrives as text. */
import { formatDate, formatMoney } from "@marunthagam/ui";

export const COLLECT = "payment.collection.record";

export type SharedReceipt = {
  docNo?: string;
  receiptDate?: string;
  customerName?: string;
  branchName?: string;
  amount?: string;
  modeLabel?: string;
  reference?: string;
  chequeNo?: string;
  chequeBank?: string;
  onAccount?: string;
  status?: string;
  allocations?: { docNo?: string; amount?: string }[];
};

export function receiptShareText(r: SharedReceipt, businessName?: string): string {
  const lines = [
    `Receipt ${r.docNo ?? ""}`,
    [businessName, r.branchName].filter(Boolean).join(", "),
    ...(r.status === "REVERSED" ? ["CANCELLED: this receipt was reversed."] : []),
    `Date: ${formatDate(r.receiptDate)}`,
    `Received from: ${r.customerName ?? ""}`,
    `Amount: ${formatMoney(r.amount)} by ${r.modeLabel ?? ""}`,
    ...(r.reference ? [`Reference: ${r.reference}`] : []),
    ...(r.chequeNo ? [`Cheque ${r.chequeNo}, ${r.chequeBank ?? ""} (subject to clearance)`] : []),
    ...(r.allocations ?? []).map((a) => `Invoice ${a.docNo ?? ""}: ${formatMoney(a.amount)}`),
    ...(Number(r.onAccount ?? 0) > 0 ? [`On account: ${formatMoney(r.onAccount)}`] : []),
  ];
  return lines.filter(Boolean).join("\n");
}

export const whatsappHref = (text: string) => `https://wa.me/?text=${encodeURIComponent(text)}`;
