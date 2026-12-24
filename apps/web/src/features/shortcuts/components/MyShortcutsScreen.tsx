"use client";

import { useState } from "react";
import { useKeyText, Button, Callout, Icon, Input, PageHeader } from "@marunthagam/ui";
import { useResetAllShortcuts, useMyShortcuts } from "../queries";
import { ShortcutList } from "./ShortcutList";

/**
 * My keyboard shortcuts (/me/shortcuts, NAV-04, MKT-08): every shortcut in KEYBOARD_SHORTCUTS.md with its keys and whether
 * it works today. Open to everyone signed in. A person can change any single key combination (not the G / N sequences),
 * with a conflict check and a reset; the changes are theirs alone and are kept on the server. Not built: syncing to the
 * desktop app.
 */
export function MyShortcutsScreen() {
  const keyText = useKeyText();
  const [query, setQuery] = useState("");
  const mine = useMyShortcuts();
  const resetAll = useResetAllShortcuts();
  const changed = mine.data?.items?.length ?? 0;
  return (
    <div className="flex flex-col gap-4" data-testid="my-shortcuts">
      <PageHeader eyebrow="Profile" title="My keyboard shortcuts" description={keyText("The same key means the same thing on every screen. Press Ctrl+/ anywhere to see this list.")} className="mb-0" />
      <Callout tone="info">Press Change, then the keys you want. Only you see your changes. The G and N sequences can't be changed.</Callout>
      <div className="relative flex items-center sm:w-[380px]">
        <Icon name="search" className="pointer-events-none absolute left-3 text-ink-3" />
        <Input type="search" value={query} onChange={(e) => setQuery(e.target.value)} placeholder="Search by action or key" aria-label="Search shortcuts" className="pl-9" data-testid="shortcut-search" />
      </div>
      {changed > 0 && (
        <div className="flex items-center gap-3 text-[13px] text-ink-3">
          {`You changed ${changed} shortcut${changed === 1 ? "" : "s"}.`}
          <Button variant="outline" size="sm" loading={resetAll.isPending} onClick={() => resetAll.mutate()} data-testid="shortcut-reset-all">
            Reset all to the defaults
          </Button>
        </div>
      )}
      <ShortcutList query={query} badges editable />
    </div>
  );
}
