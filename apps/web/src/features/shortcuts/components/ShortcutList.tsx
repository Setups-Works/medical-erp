"use client";

import { Badge, Kbd } from "@marunthagam/ui";
import { GROUPS, combosOf, isChangeable, shortcutsIn, type ShortcutSpec } from "@/config/shortcuts";
import { useShortcutOverrides } from "../queries";
import { shortcutState } from "../state";
import { ShortcutKeyEditor } from "./ShortcutKeyEditor";

/** Keys as small key caps: "G H" is two caps, "Ctrl+K" is one, "Alt+← / Alt+→" is two. */
export function KeyCaps({ keys }: { keys: string }) {
  return (
    <span className="flex flex-wrap items-center gap-1.5">
      {combosOf(keys).map((combo) => (
        <span key={combo} className="flex items-center gap-1">
          {combo.split(" ").map((part, i) => (
            <Kbd key={`${part}-${i}`}>{part}</Kbd>
          ))}
        </span>
      ))}
    </span>
  );
}

/** Every shortcut of the document in its groups. `query` narrows by action or keys; `badges` shows what works today. */
export function ShortcutList({ query = "", badges = false, editable = false }: { query?: string; badges?: boolean; editable?: boolean }) {
  useShortcutOverrides(); // the keys in force, mine included
  const q = query.trim().toLowerCase();
  const match = (s: ShortcutSpec) => !q || s.action.toLowerCase().includes(q) || s.keys.toLowerCase().includes(q);
  const groups = GROUPS.map((g) => ({ ...g, items: shortcutsIn(g.group).filter(match) })).filter((g) => g.items.length > 0);
  if (groups.length === 0) return <p className="py-6 text-center text-[13.5px] text-ink-3">No shortcut matches.</p>;
  return (
    <div className="flex flex-col gap-6" data-testid="shortcut-list">
      {groups.map((g) => (
        <section key={g.group} aria-labelledby={`sc-${g.group}`} data-testid={`shortcut-group-${g.group}`}>
          <h2 id={`sc-${g.group}`} className="text-[13.5px] font-medium text-ink">
            {g.label}
          </h2>
          <p className="mb-2 text-[12.5px] text-ink-3">{g.hint}</p>
          <ul className="flex flex-col divide-y divide-line rounded-card shadow-[inset_0_0_0_1px_var(--line)]">
            {g.items.map((s) => (
              <li key={s.id} className="flex flex-wrap items-center gap-x-4 gap-y-1 px-4 py-2.5" data-testid="shortcut-row">
                <span className="min-w-0 flex-1 basis-56 text-[13.5px] text-ink">
                  {s.action}
                  {s.note && <span className="text-ink-3"> ({s.note})</span>}
                </span>
                <span className="flex items-center gap-3">
                  {badges && <StateBadge shortcut={s} />}
                  <KeyCaps keys={s.keys} />
                  {editable && isChangeable(s) && <ShortcutKeyEditor shortcut={s} />}
                </span>
              </li>
            ))}
          </ul>
        </section>
      ))}
    </div>
  );
}

function StateBadge({ shortcut }: { shortcut: ShortcutSpec }) {
  const state = shortcutState(shortcut);
  return <Badge tint={state.tint}>{state.label}</Badge>;
}
