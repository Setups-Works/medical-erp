"use client";

import { useState } from "react";
import Link from "next/link";
import { Dialog, DialogContent, Input } from "@marunthagam/ui";
import { shortcutSheetStore, useShortcutSheet } from "@/stores/shortcutSheet";
import { ShortcutList } from "./ShortcutList";

/** The sheet of every shortcut (`Ctrl+/`, KEYBOARD_SHORTCUTS.md rule 5). Esc closes it. */
export function ShortcutSheet() {
  const open = useShortcutSheet();
  const [query, setQuery] = useState("");
  return (
    <Dialog open={open} onOpenChange={(o) => !o && shortcutSheetStore.close()}>
      <DialogContent title="Keyboard shortcuts" description="The same keys mean the same thing on every screen." className="sm:max-w-[640px]" data-testid="shortcut-sheet">
        <Input type="search" value={query} onChange={(e) => setQuery(e.target.value)} placeholder="Search shortcuts" aria-label="Search shortcuts" />
        <ShortcutList query={query} />
        <p className="text-[12.5px] text-ink-3">
          See everything with its status on <Link href="/me/shortcuts/" className="underline underline-offset-2" onClick={() => shortcutSheetStore.close()}>My keyboard shortcuts</Link>.
        </p>
      </DialogContent>
    </Dialog>
  );
}
