"use client";

import { Button, Callout, Checkbox, Skeleton } from "@marunthagam/ui";
import { problemMessage } from "@/lib/problem";
import { useMyAlerts, useRoleAlerts, useSetMyAlert, useSetRoleAlert } from "../queries";

const LIST = "flex flex-col divide-y divide-line rounded-card shadow-[inset_0_0_0_1px_var(--line)]";
const TOGGLE = "flex min-h-8 cursor-pointer items-start gap-2 text-[13.5px] text-ink pointer-coarse:min-h-10";

function Failed({ error, onRetry }: { error: unknown; onRetry: () => void }) {
  return (
    <Callout tone="critical" action={<Button variant="outline" size="sm" onClick={onRetry}>Try again</Button>}>
      {problemMessage(error, "Couldn't load the alert choices.")}
    </Callout>
  );
}

/** My own switches (ADM-04). A switch my roles turned off stays visible, with the reason. */
export function MyAlertsCard() {
  const mine = useMyAlerts();
  const set = useSetMyAlert();
  return (
    <section className="flex flex-col gap-3" aria-labelledby="my-alerts-title">
      <div>
        <h2 id="my-alerts-title" className="text-[14px] font-medium text-ink">
          My alerts
        </h2>
        <p className="text-[12.5px] text-ink-3">Untick an alert to stop getting it yourself.</p>
      </div>
      {set.isError && <Callout tone="critical">{problemMessage(set.error, "Couldn't save your choice.")}</Callout>}
      {mine.isPending ? (
        <Skeleton className="h-40 w-full" />
      ) : mine.isError ? (
        <Failed error={mine.error} onRetry={() => void mine.refetch()} />
      ) : (
        <ul className={LIST}>
          {(mine.data.alerts ?? []).map((a) => (
            <li key={a.code} className="px-4 py-2">
              <label className={TOGGLE}>
                <Checkbox className="mt-0.5" checked={a.enabled ?? true} disabled={set.isPending} onChange={(e) => set.mutate({ code: a.code ?? "", enabled: e.target.checked })} data-testid={`my-alert-${a.code}`} />
                <span>
                  {a.label}
                  {a.offForMyRoles && <span className="block text-[12.5px] text-ink-3">Switched off for your role, so it doesn&rsquo;t reach you.</span>}
                </span>
              </label>
            </li>
          ))}
        </ul>
      )}
    </section>
  );
}

/** Which roles get which alert (ADM-04). Everyone with view sees it; manage changes it. */
export function RoleAlertsCard({ canManage }: { canManage: boolean }) {
  const roles = useRoleAlerts(true);
  const set = useSetRoleAlert();
  return (
    <section className="flex flex-col gap-3" aria-labelledby="role-alerts-title">
      <div>
        <h2 id="role-alerts-title" className="text-[14px] font-medium text-ink">
          Who gets each alert
        </h2>
        <p className="text-[12.5px] text-ink-3">Untick a role to stop that alert for it. Someone with two roles still gets it if either one is ticked.</p>
      </div>
      {set.isError && <Callout tone="critical">{problemMessage(set.error, "Couldn't save the choice.")}</Callout>}
      {roles.isPending ? (
        <Skeleton className="h-40 w-full" />
      ) : roles.isError ? (
        <Failed error={roles.error} onRetry={() => void roles.refetch()} />
      ) : (
        <ul className={LIST}>
          {(roles.data.alerts ?? []).map((a) => (
            <li key={a.code} className="px-4 py-3">
              <fieldset className="flex flex-wrap gap-x-4 gap-y-1">
                <legend className="mb-1 text-[13.5px] font-medium text-ink">{a.label}</legend>
                {(roles.data.roles ?? []).map((r) => (
                  <label key={r.code} className={TOGGLE}>
                    <Checkbox
                      className="mt-0.5"
                      checked={!(a.offRoles ?? []).includes(r.code ?? "")}
                      disabled={!canManage || set.isPending}
                      onChange={(e) => set.mutate({ role: r.code ?? "", code: a.code ?? "", enabled: e.target.checked })}
                      data-testid={`role-alert-${a.code}-${r.code}`}
                    />
                    <span>{r.label}</span>
                  </label>
                ))}
              </fieldset>
            </li>
          ))}
        </ul>
      )}
    </section>
  );
}
