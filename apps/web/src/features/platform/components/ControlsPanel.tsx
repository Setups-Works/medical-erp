"use client";

import { useControls } from "../securityQueries";
import { ControlRow } from "./ControlRow";
import { AREA, ListState } from "./SecurityPart";

/** Supply-chain (SEC-08), API and edge (SEC-10) and secure-development (SEC-14) controls, grouped, with their evidence. */
export function ControlsPanel({ canManage }: { canManage: boolean }) {
  const controls = useControls();
  const items = controls.data?.items ?? [];
  return (
    <div className="flex flex-col gap-6 pt-3">
      <ListState query={controls} isEmpty={items.length === 0} emptyTitle="No controls listed.">
        {Object.entries(AREA).map(([area, label]) => {
          const rows = items.filter((c) => c.area === area);
          if (rows.length === 0) return null;
          return (
            <section key={area} className="flex flex-col gap-2" aria-label={label}>
              <h2 className="text-[15px] font-medium text-ink">{label}</h2>
              <ul className="flex flex-col divide-y divide-line rounded-card shadow-[inset_0_0_0_1px_var(--line)]" data-testid={`controls-${area}`}>
                {rows.map((c) => (
                  <li key={`${c.code}-${c.version}`} data-testid={`control-${c.code}`}>
                    <ControlRow control={c} canManage={canManage} />
                  </li>
                ))}
              </ul>
            </section>
          );
        })}
      </ListState>
    </div>
  );
}
