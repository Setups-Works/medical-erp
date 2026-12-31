"use client";

import { useEffect, useRef } from "react";
import { cn } from "@/lib/cn";
import { Icon } from "./Icon";

/** A pop-up over the page; full screen on phones. Closes with the button, Esc or a click outside. Its content exists only while it is open. */
export function Sheet({ open, onClose, title, className, children }: { open: boolean; onClose: () => void; title: string; className?: string; children: React.ReactNode }) {
  const ref = useRef<HTMLDialogElement>(null);
  useEffect(() => {
    if (open) ref.current?.showModal();
    else ref.current?.close();
  }, [open]);
  // The browser reports a close a moment late; by then the pop-up may be open again, and that report must not shut it.
  return (
    <dialog ref={ref} aria-label={title} onClose={() => { if (!ref.current?.open) onClose(); }} onCancel={(e) => { e.preventDefault(); onClose(); }} onClick={(e) => { if (e.target === e.currentTarget) onClose(); }}
      className={cn("sheet m-auto w-full max-w-[1240px] rounded-panel bg-paper text-ink shadow-float max-sm:h-dvh max-sm:max-h-none max-sm:max-w-none max-sm:rounded-none sm:w-[calc(100%-48px)]", className)}>
      {open && (
        <div className="px-5 pb-6 sm:px-12 sm:pb-12">
          <div className="sticky top-0 z-10 flex items-start justify-between gap-4 bg-paper py-4 sm:-mr-7 sm:pt-6 sm:pb-7">
            <h2 className="h-section pt-1 sm:pt-4">{title}</h2>
            <button type="button" aria-label="Close" onClick={onClose} className="grid size-12 shrink-0 place-items-center rounded-full bg-ink text-paper transition-colors hover:bg-green"><Icon name="close" /></button>
          </div>
          {children}
        </div>
      )}
    </dialog>
  );
}
