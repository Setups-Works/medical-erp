"use client";

import { usePrivilegedOptions } from "../privilegedQueries";
import { PrivilegedActionRow } from "./PrivilegedActionRow";
import { PrivilegedSettingRow } from "./PrivilegedSettingRow";
import { ListState } from "./SecurityPart";

/** The switches, the limits and which actions are gated. Everything here is data, not code. */
export function PrivilegedSettingsPanel({ canManage }: { canManage: boolean }) {
  const options = usePrivilegedOptions();
  const settings = options.data?.settings ?? [];
  const actions = options.data?.actions ?? [];
  return (
    <div className="flex flex-col gap-6 pt-3">
      <section className="flex flex-col gap-3" aria-labelledby="pset-h">
        <h2 id="pset-h" className="text-[15px] font-medium text-ink">
          Switches and limits
        </h2>
        <p className="max-w-2xl text-[12.5px] text-ink-3">All three switches ship off. Switch each on once every staff member has a key and a second person can approve. Builder&apos;s rules, to be confirmed.</p>
        <ListState query={options} isEmpty={settings.length === 0} emptyTitle="No settings.">
          <ul className="flex flex-col divide-y divide-line rounded-card shadow-[inset_0_0_0_1px_var(--line)]" data-testid="pset-list">
            {settings.map((s) => (
              <li key={`${s.code}-${s.version}`}>
                <PrivilegedSettingRow setting={s} canManage={canManage} />
              </li>
            ))}
          </ul>
        </ListState>
      </section>
      <section className="flex flex-col gap-3" aria-labelledby="pact-h">
        <h2 id="pact-h" className="text-[15px] font-medium text-ink">
          Gated actions
        </h2>
        <ListState query={options} isEmpty={actions.length === 0} emptyTitle="No gated actions.">
          <ul className="flex flex-col divide-y divide-line rounded-card shadow-[inset_0_0_0_1px_var(--line)]" data-testid="pact-list">
            {actions.map((a) => (
              <li key={`${a.code}-${a.version}`}>
                <PrivilegedActionRow action={a} canManage={canManage} />
              </li>
            ))}
          </ul>
        </ListState>
      </section>
    </div>
  );
}
