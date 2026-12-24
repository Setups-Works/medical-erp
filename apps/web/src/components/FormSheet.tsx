"use client";

import { Sheet } from "@marunthagam/ui";

/** Add / edit form in the right-side drawer. Children mount only while open, so each opening starts with a fresh form. */
export function FormSheet({ open, title, onClose, children }: { open: boolean; title: string; onClose: () => void; children: React.ReactNode }) {
  return (
    <Sheet open={open} onOpenChange={(o) => !o && onClose()} title={title}>
      {open ? children : null}
    </Sheet>
  );
}
