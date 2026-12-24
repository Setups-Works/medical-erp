"use client";

import { useState } from "react";
import type { HelpView } from "@marunthagam/api-client";
import { Button, Callout, Card } from "@marunthagam/ui";
import { problemMessage } from "@/lib/problem";
import { NOT_USABLE_YET, formatInstantInZone } from "../help";
import { useSupportEvents } from "../queries";

const STEP = 20;
const MAX = 100;

/** Card 3: what support did with the access, newest first. The list is written by Marunthagam's future support tools; today it is empty. */
export function HelpActivityCard({ help }: { help: HelpView }) {
  const zone = help.limits?.timeZone ?? "Asia/Kolkata";
  const total = help.eventsTotal ?? 0;
  const [size, setSize] = useState(STEP);
  const more = useSupportEvents(size, size > STEP);
  const events = size > STEP && more.data?.items ? more.data.items : (help.events ?? []);
  const canMore = events.length < total && events.length < MAX;
  return (
    <Card className="flex flex-col gap-3" data-testid="help-activity">
      <div>
        <h2 className="text-[15px] font-medium text-ink">What support did</h2>
        <p className="mt-1 text-[13.5px] text-ink-2">Everything support does with your access is listed here, with who did it and when.</p>
      </div>
      <p className="text-[13px] text-ink-3">{NOT_USABLE_YET}</p>
      {events.length === 0 ? (
        <p className="rounded-tile px-4 py-3 text-[13.5px] text-ink-2 shadow-[inset_0_0_0_1px_var(--line)]" data-testid="help-activity-empty">
          No support activity yet.
        </p>
      ) : (
        <ul className="flex flex-col divide-y divide-line rounded-tile shadow-[inset_0_0_0_1px_var(--line)]" data-testid="help-events">
          {events.map((e) => (
            <li key={e.id} className="flex flex-col gap-0.5 px-4 py-3 text-[13px]" data-testid="help-event">
              <p className="min-w-0 break-words font-medium text-ink">{e.summary}</p>
              <p className="text-ink-3">
                {e.actorName} · {formatInstantInZone(e.occurredAt, zone)}
                {e.entityType ? ` · ${e.entityType}${e.entityId ? ` ${e.entityId}` : ""}` : ""}
              </p>
            </li>
          ))}
        </ul>
      )}
      {more.isError && <Callout tone="critical">{problemMessage(more.error, "Couldn't load more.")}</Callout>}
      {canMore && (
        <div>
          <Button variant="outline" size="sm" loading={more.isFetching} onClick={() => setSize((s) => Math.min(s + STEP, MAX))}>
            Show more
          </Button>
        </div>
      )}
    </Card>
  );
}
