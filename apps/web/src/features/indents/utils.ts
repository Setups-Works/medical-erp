import type { Tint } from "@marunthagam/ui";

/** The indent states in words, with the colour (never colour alone: the label is always shown). */
export const STATUS: Record<string, { label: string; tint: Tint; hint: string }> = {
  DRAFT: { label: "Draft", tint: "slate", hint: "Not sent to head office yet." },
  SUBMITTED: { label: "With head office", tint: "blue", hint: "Waiting for head office." },
  PARTIAL: { label: "Partly handled", tint: "amber", hint: "Head office has handled some lines." },
  FULFILLED: { label: "Fulfilled", tint: "green", hint: "Every line was ordered or sent." },
  CLOSED: { label: "Closed", tint: "slate", hint: "Every line was declined." },
  CANCELLED: { label: "Cancelled", tint: "red", hint: "The outlet withdrew it." },
};

export const statusMeta = (s: string | undefined) => STATUS[s ?? ""] ?? { label: s ?? "", tint: "slate" as Tint, hint: "" };

/** What happened to one line. */
export function lineOutcome(l: { fulfilment?: string; purchaseOrder?: { docNo?: string; status?: string }; stockTransfer?: { docNo?: string; status?: string }; declinedReason?: string; qtyFulfilled?: string; qty?: string }): string {
  if (l.fulfilment === "PURCHASE") return `On purchase order ${l.purchaseOrder?.docNo ?? ""}`.trim();
  if (l.fulfilment === "TRANSFER") {
    const t = l.stockTransfer;
    const state = t?.status === "RECEIVED" ? "received" : t?.status === "CANCELLED" ? "cancelled" : "in transit";
    const part = l.qtyFulfilled && l.qty && l.qtyFulfilled !== l.qty ? ` (${l.qtyFulfilled} of ${l.qty})` : "";
    return `Sent by transfer ${t?.docNo ?? ""}, ${state}${part}`.replace(/\s+,/, ",");
  }
  if (l.fulfilment === "DECLINED") return `Declined: ${l.declinedReason ?? ""}`;
  return "Waiting";
}

/** Branch choices for a Select; the "all" choice is a word that is never sent. */
export const ALL = "ALL";
export const branchOptions = (branches: { id?: string; name?: string }[] | undefined, all = true) => [...(all ? [{ value: ALL, label: "All outlets" }] : []), ...(branches ?? []).map((b) => ({ value: b.id ?? "", label: b.name ?? "" }))];

/** A new client UUID for an Idempotency-Key. */
export const newKey = () => crypto.randomUUID();
