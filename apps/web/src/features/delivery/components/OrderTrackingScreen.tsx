"use client";

import { useSearchParams } from "next/navigation";
import { Callout, Card, Skeleton, formatMoney } from "@marunthagam/ui";
import { formatDateTime } from "@/features/reports/utils";
import { problemMessage } from "@/lib/problem";
import { useTracking } from "../trackingQueries";

const NOW: Record<string, string> = {
  NEW: "The shop has your order.",
  ASSIGNED: "Your order is being prepared.",
  OUT: "Your order is on the way.",
  DELIVERED: "Your order was delivered.",
  FAILED: "We couldn’t deliver your order. The shop will try again.",
  CANCELLED: "This order was cancelled.",
};
const STEP: Record<string, string> = { NEW: "Order taken", OUT: "Out for delivery", DELIVERED: "Delivered", FAILED: "Not delivered", CANCELLED: "Cancelled" };

/** /track/?t=… (DLV-02): what a customer sees from the link they got. No sign-in. */
export function OrderTrackingScreen() {
  const token = useSearchParams().get("t") ?? "";
  const tracking = useTracking(token);
  const d = tracking.data;
  const status = d?.status ?? "";
  return (
    <main className="mx-auto flex min-h-dvh max-w-md flex-col justify-center gap-4 p-4">
      {token === "" ? <Callout tone="warning">This link isn&rsquo;t complete.</Callout>
        : tracking.isError && !d ? <Callout tone="warning">{problemMessage(tracking.error, "This link isn’t valid.")}</Callout>
        : !d ? <Skeleton className="h-64" /> : (
          <Card className="flex flex-col gap-4 p-5" data-testid="tracking">
            <div>
              <h1 className="text-[18px] font-medium text-ink">{d.businessName}</h1>
              <p className="text-[13px] text-ink-3">Order {d.orderNumber}</p>
            </div>
            <p role="status" className="text-[16px] text-ink">{NOW[status] ?? status}</p>
            {status === "OUT" && (
              <div className="flex flex-col gap-1 text-[13px] text-ink-2">
                {d.riderName && <p>{d.riderName} is bringing it.</p>}
                {d.mapUrl ? <p><a className="underline underline-offset-2" href={d.mapUrl} target="_blank" rel="noopener noreferrer">See the rider on a map</a>{d.locationAt && `, as of ${formatDateTime(d.locationAt)}`}</p> : <p>The rider isn&rsquo;t sharing a location right now.</p>}
              </div>
            )}
            {d.amountToPay && <p className="text-[13.5px] text-ink">To pay on delivery: <strong className="font-medium">{formatMoney(d.amountToPay)}</strong></p>}
            <ol className="flex flex-col gap-1.5 border-t border-line pt-3 text-[13px]">
              {(d.steps ?? []).map((s, i) => <li key={i} className="flex justify-between gap-3"><span className="text-ink-2">{STEP[s.status ?? ""] ?? s.status}</span><span className="text-ink-3">{formatDateTime(s.at ?? "")}</span></li>)}
            </ol>
            {d.shopPhone && <p className="text-[13px] text-ink-2">Questions? Call the shop: <a className="underline underline-offset-2" href={`tel:${d.shopPhone}`}>{d.shopPhone}</a></p>}
          </Card>
        )}
    </main>
  );
}
