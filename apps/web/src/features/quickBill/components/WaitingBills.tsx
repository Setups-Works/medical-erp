"use client";

import { useState } from "react";
import { useQueryClient } from "@tanstack/react-query";
import { Button, Callout, formatMoney } from "@marunthagam/ui";
import { formatStamp } from "@/features/purchase/utils";
import { keys } from "@/lib/query/keys";
import { fromEarlierDay, removeQueued, type QueuedBill } from "../queue";
import { sendQueuedBills } from "../send";

/** Bills kept on this phone that the server hasn't saved yet. */
export function WaitingBills({ bills }: { bills: QueuedBill[] }) {
  const qc = useQueryClient();
  const [discarding, setDiscarding] = useState("");
  if (bills.length === 0) return null;
  const send = (key: string) => void sendQueuedBills(key).then(() => qc.invalidateQueries({ queryKey: keys.pos.all }));
  return (
    <section aria-label="Waiting bills" className="flex flex-col gap-2" data-testid="quick-waiting">
      <Callout tone="warning">
        {bills.length === 1 ? "1 bill is kept on this phone and isn't saved in Marunthagam yet." : `${bills.length} bills are kept on this phone and aren't saved in Marunthagam yet.`} Don&rsquo;t clear the browser&rsquo;s data.
      </Callout>
      <ul className="flex flex-col divide-y divide-line rounded-tile border border-line bg-raised px-3">
        {bills.map((b) => {
          const old = fromEarlierDay(b, new Date());
          return (
            <li key={b.key} className="flex flex-col gap-1.5 py-2.5" data-testid="quick-waiting-bill">
              <p className="flex justify-between gap-3 text-[13px] text-ink-2">
                <span>{formatStamp(b.queuedAt)} · {b.body.lines?.length === 1 ? "1 line" : `${b.body.lines?.length ?? 0} lines`}</span>
                <span className="font-mono tabular-nums text-ink">{formatMoney(b.total)}</span>
              </p>
              {b.problem && <p role="alert" className="text-[12.5px] text-critical">{b.problem}</p>}
              {old && !b.problem && <p className="text-[12.5px] text-ink-2">Kept on an earlier day. It will be dated today if you send it.</p>}
              <div className="flex flex-wrap gap-2">
                <Button size="sm" variant="outline" onClick={() => send(b.key)}>{old ? "Send with today’s date" : "Send now"}</Button>
                {discarding === b.key ? (
                  <>
                    <Button size="sm" variant="outline" onClick={() => removeQueued(b.key)} data-testid="quick-discard-confirm">Discard it for good</Button>
                    <Button size="sm" variant="ghost" onClick={() => setDiscarding("")}>Keep</Button>
                  </>
                ) : (
                  <Button size="sm" variant="ghost" onClick={() => setDiscarding(b.key)}>Discard</Button>
                )}
              </div>
            </li>
          );
        })}
      </ul>
    </section>
  );
}
