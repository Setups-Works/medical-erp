"use client";

import { Button } from "@marunthagam/ui";
import { useShortcut } from "@/hooks/useGoToShortcuts";

/** A list screen's one primary action, also on `C` (KEYBOARD_SHORTCUTS.md "Create new"). */
export function NewButton({ onClick, children, "data-testid": testId }: { onClick: () => void; children: React.ReactNode; "data-testid"?: string }) {
  useShortcut("list.create-new-same", onClick);
  useShortcut("list.create-new-tally", onClick);
  return (
    <Button onClick={onClick} data-testid={testId}>
      {children}
      <kbd aria-hidden className="hidden rounded-xs font-mono text-[11px] font-normal opacity-70 sm:inline">
        C
      </kbd>
    </Button>
  );
}
