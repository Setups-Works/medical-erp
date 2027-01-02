"use client";

import { useEffect } from "react";
import { toast } from "sonner";
import { hardwareBridge } from "@/lib/desktopHardware";

/** What the customer's pole display shows while a bill is made. Null leaves the display as it is. */
export function displayLines(item: string | undefined, total: string | undefined): [string, string] | null {
  return total === undefined ? null : [item ?? "", `TOTAL Rs ${total}`];
}

/** A cash payment with money in it is why the drawer opens; card, UPI and credit bills leave it shut. */
export const takesCash = (payments: readonly { tender?: string; amount?: string }[]): boolean => payments.some((p) => p.tender === "CASH" && /[1-9]/.test(p.amount ?? ""));

export function usePoleDisplay(item: string | undefined, total: string | undefined, inFront = true) {
  useEffect(() => {
    // Another tab's bill is the one the customer is looking at.
    if (!inFront) return;
    const lines = displayLines(item, total);
    if (lines) void hardwareBridge()?.display(...lines);
  }, [item, total, inFront]);
}

/** After a bill is saved: open this counter's drawer for cash and thank the customer. Never holds up or undoes a bill. */
export function afterBill(hasCashDrawer: boolean, payments: readonly { tender?: string; amount?: string }[], change: string | undefined) {
  const hardware = hardwareBridge();
  if (!hardware) return;
  void hardware.display("THANK YOU", /[1-9]/.test(change ?? "") ? `CHANGE Rs ${change}` : "");
  if (!hasCashDrawer || !takesCash(payments)) return;
  void hardware.openDrawer().then((r) => {
    if (!r.ok && r.reason !== "not-set-up") toast.warning("The cash drawer didn't open. Check it in Devices.");
  });
}
