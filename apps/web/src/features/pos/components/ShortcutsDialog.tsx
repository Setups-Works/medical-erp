"use client";

import { Dialog, DialogContent, Kbd } from "@marunthagam/ui";
import { ALL_KEYS } from "../shortcuts";

/** "?": every key of the counter (docs/design/POS_KEYBOARD.md). */
export function ShortcutsDialog({ onClose, onClosed }: { onClose: () => void; onClosed: () => void }) {
  return (
    <Dialog open onOpenChange={(open) => !open && onClose()}>
      <DialogContent className="sm:max-w-[560px]" title="Keyboard shortcuts" description="A barcode scanner works from anywhere the search box is ready." onCloseAutoFocus={(e) => { e.preventDefault(); onClosed(); }}>
        <dl className="grid max-h-[60dvh] gap-x-6 gap-y-2 overflow-y-auto text-[13.5px] sm:grid-cols-2" data-testid="pos-shortcuts">
          {ALL_KEYS.map(([key, label]) => (
            <div key={key} className="flex items-center justify-between gap-3"><dt className="text-ink-2">{label}</dt><dd className="shrink-0"><Kbd>{key}</Kbd></dd></div>
          ))}
        </dl>
      </DialogContent>
    </Dialog>
  );
}
