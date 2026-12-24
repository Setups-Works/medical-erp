"use client";

import { useState } from "react";
import type { PosSafetyWarning } from "@marunthagam/api-client";
import { Badge, Button, Callout, Checkbox, Dialog, DialogContent } from "@marunthagam/ui";

const KIND = { ALLERGY: ["Allergy", "red"], DUPLICATE: ["Same salt twice", "amber"], INTERACTION: ["Interaction", "amber"] } as const;

/**
 * CMP-13: each safety warning is read and ticked before the bill is saved; who confirmed it is recorded with the bill. When
 * the business wants a pharmacist's word and this person isn't one, it says so instead.
 */
export function SafetyDialog({ warnings, mayConfirm, action, onConfirm, onClose, onClosed }: {
  warnings: PosSafetyWarning[];
  mayConfirm: boolean;
  /** What happens after confirming, for the button. */
  action: string;
  onConfirm: (keys: string[]) => void;
  onClose: () => void;
  onClosed: () => void;
}) {
  const [read, setRead] = useState<string[]>([]);
  const all = warnings.every((w) => read.includes(w.key ?? ""));
  return (
    <Dialog open onOpenChange={(open) => !open && onClose()}>
      <DialogContent
        title="Check before supplying"
        description="From the customer's profile and the drug reference. A pharmacist decides."
        onCloseAutoFocus={(e) => { e.preventDefault(); onClosed(); }}
        footer={mayConfirm && <Button disabled={!all} onClick={() => onConfirm(read)} data-testid="pos-safety-confirm">{action}</Button>}
      >
        <div className="flex flex-col gap-3" data-testid="pos-safety">
          {!mayConfirm && <Callout tone="warning"><span data-testid="pos-safety-pharmacist">A pharmacist must confirm this bill. Hold it (F6) and ask them to recall it.</span></Callout>}
          <ul className="max-h-[50dvh] divide-y divide-line overflow-y-auto rounded-tile shadow-[inset_0_0_0_1px_var(--line)]">
            {warnings.map((w) => {
              const key = w.key ?? "";
              const [label, tint] = KIND[w.kind ?? "INTERACTION"];
              return (
                <li key={key}>
                  <label className="flex cursor-pointer items-start gap-3 px-3.5 py-2.5 text-[13.5px] text-ink-2">
                    {mayConfirm && <Checkbox className="mt-0.5" checked={read.includes(key)} onChange={(e) => setRead(e.target.checked ? [...read, key] : read.filter((k) => k !== key))} data-testid="pos-safety-check" />}
                    <span className="min-w-0"><Badge tint={tint}>{label}</Badge><span className="mt-1 block break-words">{w.message}</span></span>
                  </label>
                </li>
              );
            })}
          </ul>
        </div>
      </DialogContent>
    </Dialog>
  );
}
