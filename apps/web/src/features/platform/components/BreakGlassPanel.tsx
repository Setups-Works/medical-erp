"use client";

import { useState } from "react";
import { Badge, Button, Callout } from "@marunthagam/ui";
import { formatDateTime } from "@/features/reports/utils";
import { problemMessage } from "@/lib/problem";
import { useBreakGlassEvents, usePrivilegedStaff, useSetBreakGlassActive } from "../privilegedQueries";
import { usePlatformStaff } from "../session";
import { BreakGlassAccountForm } from "./BreakGlassAccountForm";
import { BreakGlassEventRow } from "./BreakGlassEventRow";
import { ListState } from "./SecurityPart";

/** Break-glass: the sealed emergency account, and the log of every time it was used. Each use is alerted and reviewed. */
export function BreakGlassPanel() {
  const staff = usePlatformStaff();
  const can = (p: string) => staff?.permissions?.includes(p) ?? false;
  const accounts = usePrivilegedStaff();
  const events = useBreakGlassEvents();
  const setActive = useSetBreakGlassActive();
  const [creating, setCreating] = useState(false);
  const sealed = (accounts.data?.items ?? []).filter((s) => s.breakGlass);
  const items = events.data?.items ?? [];

  return (
    <div className="flex flex-col gap-6 pt-3">
      <section className="flex flex-col gap-3" aria-labelledby="bgacc-h">
        <div className="flex flex-wrap items-center justify-between gap-3">
          <div>
            <h2 id="bgacc-h" className="text-[15px] font-medium text-ink">
              Emergency accounts
            </h2>
            <p className="max-w-2xl text-[12.5px] text-ink-3">For when nobody can sign in the usual way. It signs in at &quot;Emergency access&quot; on the staff sign-in page with a reason, gets every right for a short time, raises a critical alert and is reviewed afterwards. It cannot sign in the normal way.</p>
          </div>
          {can("platform.privileged.manage") && !creating && (
            <Button variant="outline" onClick={() => setCreating(true)} data-testid="bg-account-new">
              New emergency account
            </Button>
          )}
        </div>
        {creating && <BreakGlassAccountForm onDone={() => setCreating(false)} onCancel={() => setCreating(false)} />}
        <ListState query={accounts} isEmpty={sealed.length === 0} emptyTitle="No emergency account yet.">
          <ul className="flex flex-col divide-y divide-line rounded-card shadow-[inset_0_0_0_1px_var(--line)]" data-testid="bg-account-list">
            {sealed.map((s) => (
              <li key={s.id} className="flex flex-wrap items-center gap-3 px-4 py-3" data-testid="bg-account-row">
                <div className="min-w-0 flex-1 basis-48">
                  <p className="flex items-center gap-2 text-[13.5px] text-ink">
                    <span className="font-medium">{s.fullName}</span>
                    <Badge tint={s.active ? "green" : "slate"}>{s.active ? "On" : "Off"}</Badge>
                  </p>
                  <p className="text-[12px] text-ink-3">
                    {s.email}
                    {s.lastLoginAt ? ` · last used ${formatDateTime(s.lastLoginAt)}` : " · never used"}
                  </p>
                </div>
                {can("platform.privileged.manage") && (
                  <Button variant="outline" size="sm" disabled={setActive.isPending} onClick={() => setActive.mutate({ id: s.id ?? "", active: !s.active })} data-testid={`bg-account-toggle-${s.id}`}>
                    {s.active ? "Switch off" : "Switch on"}
                  </Button>
                )}
              </li>
            ))}
          </ul>
        </ListState>
        {setActive.error && <Callout tone="critical">{problemMessage(setActive.error, "Couldn't change the account.")}</Callout>}
      </section>
      <section className="flex flex-col gap-3" aria-labelledby="bglog-h">
        <h2 id="bglog-h" className="text-[15px] font-medium text-ink">
          Break-glass log
        </h2>
        <ListState query={events} isEmpty={items.length === 0} emptyTitle="The emergency account has not been used.">
          <ul className="flex flex-col divide-y divide-line rounded-card shadow-[inset_0_0_0_1px_var(--line)]" data-testid="bg-event-list">
            {items.map((e) => (
              <li key={`${e.id}-${e.version}`} data-testid="bg-event-row">
                <BreakGlassEventRow event={e} me={staff?.id ?? ""} canReview={can("platform.privileged.approve")} />
              </li>
            ))}
          </ul>
        </ListState>
      </section>
    </div>
  );
}
