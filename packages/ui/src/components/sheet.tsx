"use client";

import * as D from "@radix-ui/react-dialog";
import { useContext } from "react";
import { cn } from "../cn";
import { Icon } from "../icons/icon";
import { focusFirstField } from "./focusFirstField";
import { OverlayScope } from "./overlayScope";

/**
 * Side drawer for create / edit forms (DESIGN_LANGUAGE §3): slides over the right edge, the list stays visible behind a
 * dimmed paper, full width on phones. Focus is trapped and returned, Esc and the "x" close it. `title` is the accessible name.
 */
export function Sheet({
  open,
  onOpenChange,
  title,
  description,
  children,
  className,
}: {
  open: boolean;
  onOpenChange: (open: boolean) => void;
  title: React.ReactNode;
  description?: React.ReactNode;
  children: React.ReactNode;
  className?: string;
}) {
  const shown = useContext(OverlayScope);
  return (
    <D.Root open={open && shown} onOpenChange={onOpenChange}>
      <D.Portal>
        <D.Overlay className="meno-overlay fixed inset-0 z-50 bg-ink/30" />
        <D.Content
          onOpenAutoFocus={focusFirstField}
          className={cn("meno-sheet fixed inset-y-0 right-0 z-50 flex w-full flex-col bg-raised text-ink shadow-pop outline-none sm:max-w-[560px] sm:border-l sm:border-line", className)}
          data-testid="sheet"
        >
          <div className="flex shrink-0 items-start justify-between gap-3 border-b border-line px-5 py-4">
            <div className="min-w-0">
              <D.Title className="font-display text-[17px] leading-snug font-semibold text-ink">{title}</D.Title>
              {description ? <D.Description className="mt-1 text-[13.5px] text-ink-3">{description}</D.Description> : <D.Description className="sr-only">{typeof title === "string" ? title : "Form"}</D.Description>}
            </div>
            <D.Close aria-label="Close" className="-mt-1 -mr-1 inline-flex size-8 shrink-0 items-center justify-center rounded-tab text-ink-3 hover:bg-hover hover:text-ink focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring pointer-coarse:size-10">
              <Icon name="x" />
            </D.Close>
          </div>
          {/* The forms keep their own card frame elsewhere; inside the drawer they sit flat. */}
          <div className="flex-1 overflow-y-auto p-5 [&>form]:rounded-none [&>form]:p-0 [&>form]:shadow-none">{children}</div>
        </D.Content>
      </D.Portal>
    </D.Root>
  );
}
