"use client";

import { useState } from "react";
import { useSearchParams } from "next/navigation";
import { Button, Callout, Card, Skeleton } from "@marunthagam/ui";
import { problemMessage } from "@/lib/problem";
import { useRiderSharing, useSharePosition, useStopSharing } from "../trackingQueries";
import { usePositionSharing } from "../usePositionSharing";

/** /track/rider/?t=… (DLV-02): a rider shares where they are while they carry an order. Nothing starts by itself. */
export function RiderSharingScreen() {
  const token = useSearchParams().get("t") ?? "";
  const [on, setOn] = useState(false);
  const view = useRiderSharing(token);
  const share = useSharePosition(token);
  const stop = useStopSharing(token);
  const d = view.data;
  const out = d?.ordersOut ?? [];
  const problem = usePositionSharing(on && out.length > 0, d?.refreshSeconds ?? 0, (p) => share.mutate(p));
  const end = () => {
    setOn(false);
    stop.mutate();
  };
  return (
    <main className="mx-auto flex min-h-dvh max-w-md flex-col justify-center gap-4 p-4">
      {token === "" ? <Callout tone="warning">This link isn&rsquo;t complete.</Callout>
        : view.isError && !d ? <Callout tone="warning">{problemMessage(view.error, "This link isn’t valid.")}</Callout>
        : !d ? <Skeleton className="h-56" /> : (
          <Card className="flex flex-col gap-4 p-5" data-testid="rider-sharing">
            <div>
              <h1 className="text-[18px] font-medium text-ink">Share your location</h1>
              <p className="text-[13px] text-ink-3">{d.riderName}, {d.businessName}</p>
            </div>
            <p className="text-[13.5px] text-ink-2">{out.length === 0 ? "You have no order out for delivery, so nothing is shared." : `Out for delivery: ${out.map((n) => `#${n}`).join(", ")}`}</p>
            {problem && <Callout tone="warning">{problem}</Callout>}
            {share.isError && <Callout tone="critical">{problemMessage(share.error, "Couldn’t send your location. Trying again.")}</Callout>}
            {stop.isError && <Callout tone="critical">{problemMessage(stop.error, "Couldn’t stop. Try again.")}</Callout>}
            {on ? (
              <>
                {out.length > 0 && d.sharing && !problem && <p role="status" className="text-[13.5px] text-ink">Sharing. Keep this page open.</p>}
                <Button variant="outline" onClick={end}>Stop sharing</Button>
              </>
            ) : <Button disabled={out.length === 0} onClick={() => setOn(true)}>Start sharing</Button>}
            <p className="text-[12.5px] text-ink-3">Customers waiting for these orders see where you are. Only your latest position is kept, and it is removed when you stop or when your last order is finished.</p>
          </Card>
        )}
    </main>
  );
}
