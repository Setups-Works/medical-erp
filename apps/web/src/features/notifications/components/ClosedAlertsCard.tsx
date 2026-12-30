"use client";

import { useEffect, useState } from "react";
import { Checkbox } from "@marunthagam/ui";

type Bridge = { get(): Promise<boolean>; set(on: boolean): Promise<boolean> };
const bridge = (): Bridge | null => (typeof window === "undefined" ? null : ((window as unknown as { meno?: { closedAlerts?: Bridge } }).meno?.closedAlerts ?? null));

/** Desktop app only: alerts while its window is closed. The choice is this computer's, not the business's. */
export function ClosedAlertsCard() {
  const [on, setOn] = useState<boolean | null>(null);
  useEffect(() => void bridge()?.get().then(setOn), []);
  if (on === null) return null;
  return (
    <section className="flex flex-col gap-3" aria-labelledby="closed-alerts-title" data-testid="closed-alerts">
      <h2 id="closed-alerts-title" className="text-[14px] font-medium text-ink">On this computer</h2>
      <label className="flex min-h-8 cursor-pointer items-start gap-2 text-[13.5px] text-ink pointer-coarse:min-h-10">
        <Checkbox className="mt-0.5" checked={on} onChange={(e) => void bridge()?.set(e.target.checked).then(setOn)} data-testid="closed-alerts-toggle" />
        <span>
          Tell me while Marunthagam is closed
          <span className="block text-[12.5px] text-ink-3">The app keeps checking once a minute after you close its window. It stops when you sign out, quit the app, or leave the computer alone long enough to be signed out.</span>
        </span>
      </label>
    </section>
  );
}
