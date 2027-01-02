import { formatMoney, formatQty } from "./format";

type Asked = { type?: string; amount?: string; summary?: string; status?: string };

/**
 * What a request's value means: rupees for a document, a percent for a discount, units for a stock adjustment. A change to a setting
 * (ADM-19) and an export have none.
 */
export function approvalValue({ type = "", amount }: Asked): string {
  if (!amount || type === "EXPORT" || type.startsWith("SETTING_")) return "";
  if (type === "DISCOUNT") return `${formatQty(amount)}%`;
  if (type === "STOCK_ADJUSTMENT") return `${formatQty(amount)} ${formatQty(amount) === "1" ? "unit" : "units"}`;
  return formatMoney(amount);
}

/** The request in words, without the amount at its end, for a place that shows the value beside it. */
export const approvalWords = ({ summary = "" }: Asked): string => summary.replace(/,? ₹[\d,]+(\.\d+)?$/, "");

export const APPROVAL_STATUS = {
  PENDING: { label: "Waiting for a decision", tint: "amber" },
  APPROVED: { label: "Approved", tint: "green" },
  REJECTED: { label: "Rejected", tint: "red" },
  CANCELLED: { label: "Withdrawn", tint: "slate" },
} as const;
type Status = keyof typeof APPROVAL_STATUS;

export const approvalStatus = (status = ""): { label: string; tint: (typeof APPROVAL_STATUS)[Status]["tint"] } =>
  status in APPROVAL_STATUS ? APPROVAL_STATUS[status as Status] : { label: status, tint: "slate" };
