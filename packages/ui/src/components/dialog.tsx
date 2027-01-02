"use client";

import * as D from "@radix-ui/react-dialog";
import { forwardRef, useContext } from "react";
import { cn } from "../cn";
import { Icon } from "../icons/icon";
import { focusFirstField } from "./focusFirstField";
import { OverlayScope } from "./overlayScope";

export function Dialog({ open, ...props }: D.DialogProps) {
  const shown = useContext(OverlayScope);
  return <D.Root open={open === undefined ? undefined : open && shown} {...props} />;
}
export const DialogTrigger = D.Trigger;
export const DialogClose = D.Close;

type DialogContentProps = Omit<D.DialogContentProps, "title"> & {
  /** Always required: it is the dialog's accessible name. */
  title: React.ReactNode;
  description?: React.ReactNode;
  /** Buttons row at the bottom (Cancel / Save). */
  footer?: React.ReactNode;
  /** Hide the visible "x" (the dialog still closes with Esc). */
  hideClose?: boolean;
};

/**
 * Centred modal (DESIGN_LANGUAGE §3): raised surface, 12 px corners, `shadow-pop`, a dimmed paper behind. Focus is trapped
 * and returned to the trigger, Esc closes, and on phones it slides up as a bottom sheet so it fits 375 px.
 */
export const DialogContent = forwardRef<HTMLDivElement, DialogContentProps>(function DialogContent(
  { title, description, footer, hideClose, className, children, ...props },
  ref,
) {
  return (
    <D.Portal>
      <D.Overlay className="meno-overlay fixed inset-0 z-50 bg-ink/30" />
      <D.Content
        ref={ref}
        className={cn(
          "fixed z-50 flex max-h-[90dvh] flex-col gap-4 overflow-y-auto bg-raised p-5 text-ink shadow-pop outline-none",
          "inset-x-0 bottom-0 rounded-t-card sm:inset-auto sm:top-1/2 sm:left-1/2 sm:w-[calc(100%-2rem)] sm:max-w-[480px] sm:-translate-x-1/2 sm:-translate-y-1/2 sm:rounded-card",
          className,
        )}
        {...props}
        onOpenAutoFocus={props.onOpenAutoFocus ?? focusFirstField}
      >
        <div className="flex items-start justify-between gap-3">
          <div className="min-w-0">
            <D.Title className="font-display text-[17px] leading-snug font-semibold text-ink">{title}</D.Title>
            {description ? (
              <D.Description className="mt-1 text-[13.5px] text-ink-3">{description}</D.Description>
            ) : (
              <D.Description className="sr-only">{typeof title === "string" ? title : "Dialog"}</D.Description>
            )}
          </div>
          {!hideClose && (
            <D.Close aria-label="Close" className="-mt-1 -mr-1 inline-flex size-8 shrink-0 items-center justify-center rounded-tab text-ink-3 hover:bg-hover hover:text-ink focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring pointer-coarse:size-10">
              <Icon name="x" />
            </D.Close>
          )}
        </div>
        {children}
        {footer && <div className="flex flex-col-reverse gap-2 sm:flex-row sm:justify-end">{footer}</div>}
      </D.Content>
    </D.Portal>
  );
});
