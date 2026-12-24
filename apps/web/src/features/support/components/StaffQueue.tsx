"use client";

import { usePlatformStaff } from "@/features/platform/session";
import { Tickets } from "./Tickets";

/** Marunthagam's side of the help desk (ADM-11), on the platform home for staff who answer tickets. */
export function StaffQueue() {
  const staff = usePlatformStaff();
  if (!staff?.permissions?.includes("platform.support.manage")) return null;
  return (
    <section className="mt-6 flex flex-col gap-2" data-testid="support-queue">
      <h2 className="text-[15px] font-medium text-ink">Support tickets</h2>
      <p className="text-[12.5px] text-ink-3">Escalated and nearest targets come first.</p>
      <Tickets staff />
    </section>
  );
}
