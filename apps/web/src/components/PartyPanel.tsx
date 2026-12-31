"use client";

import { Button } from "@marunthagam/ui";
import { PosPanel } from "@/features/pos/components/PosPanel";

type Props = { title: string; name?: string; nameTestId?: string; onChange: () => void; changeTestId?: string; children?: React.ReactNode };

/** Who the bill or order is for, on its side panel, with the button (F3) that opens the first step again. */
export function PartyPanel({ title, name, nameTestId, onChange, changeTestId, children }: Props) {
  return (
    <PosPanel title={title} hotkey="F3">
      <div className="flex items-start justify-between gap-2">
        <p className="min-w-0 pt-1 text-[14px] font-medium break-words text-ink" data-testid={nameTestId}>{name || "Not chosen yet"}</p>
        <Button type="button" variant="outline" size="sm" onClick={onChange} data-testid={changeTestId}>Change</Button>
      </div>
      {children && <div className="text-[12.5px] text-ink-3">{children}</div>}
    </PosPanel>
  );
}
