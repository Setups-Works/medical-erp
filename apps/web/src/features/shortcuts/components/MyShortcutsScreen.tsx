"use client";

import { useState } from "react";
import { Callout, Icon, Input, PageHeader } from "@meno/ui";
import { ShortcutList } from "./ShortcutList";

/**
 * My keyboard shortcuts (/me/shortcuts, NAV-04): every shortcut in KEYBOARD_SHORTCUTS.md with its keys and whether it works
 * today. Open to everyone signed in. Changing keys, conflict checks, reset and sync to the desktop are MKT-08 (P5) and
 * are not built: the keys shown are the product's defaults.
 */
export function MyShortcutsScreen() {
  const [query, setQuery] = useState("");
  return (
    <div className="flex flex-col gap-4" data-testid="my-shortcuts">
      <PageHeader eyebrow="Profile" title="My keyboard shortcuts" description="The same key means the same thing on every screen. Press Ctrl+/ anywhere to see this list." className="mb-0" />
      <Callout tone="info">Changing a key, and resetting to the default, comes later. Today these are the keys everyone uses.</Callout>
      <div className="relative flex items-center sm:w-[380px]">
        <Icon name="search" className="pointer-events-none absolute left-3 text-ink-3" />
        <Input type="search" value={query} onChange={(e) => setQuery(e.target.value)} placeholder="Search by action or key" aria-label="Search shortcuts" className="pl-9" data-testid="shortcut-search" />
      </div>
      <ShortcutList query={query} badges />
    </div>
  );
}
