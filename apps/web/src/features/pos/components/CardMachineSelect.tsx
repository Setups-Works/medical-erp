"use client";

import { Select } from "@marunthagam/ui";
import type { CardMachine } from "../payment";

const NONE = "none";

/** Which card machine took the payment. Nothing shows when the branch has none set up. */
export function CardMachineSelect({ machines, value, onChange }: { machines: CardMachine[]; value: string | undefined; onChange: (id: string | undefined) => void }) {
  if (machines.length === 0) return null;
  return (
    <Select
      aria-label="Card machine"
      value={value ?? NONE}
      onValueChange={(v) => onChange(v === NONE ? undefined : v)}
      options={[{ value: NONE, label: "Machine not recorded" }, ...machines.map((m) => ({ value: m.id ?? "", label: m.name ?? "" }))]}
      data-testid="card-machine"
    />
  );
}
