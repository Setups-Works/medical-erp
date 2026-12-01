"use client";

import { Button } from "./button";
import { Dialog, DialogClose, DialogContent } from "./dialog";

type ConfirmDialogProps = {
  open: boolean;
  onOpenChange: (open: boolean) => void;
  title: React.ReactNode;
  /** Say what will happen and whether it can be undone. */
  description: React.ReactNode;
  confirmLabel: string;
  cancelLabel?: string;
  /** "destructive" for anything that deletes, deactivates or can't be undone. */
  tone?: "default" | "destructive";
  /** True while the request runs: the buttons are disabled and Confirm shows a spinner. */
  pending?: boolean;
  onConfirm: () => void;
};

/**
 * "Are you sure?" for a risky action (deactivate, reverse, discard). The dialog stays open until the caller closes it, so a
 * failed request can show its error instead of silently dismissing. Cancel is focused first: Enter never confirms by accident.
 */
export function ConfirmDialog({ open, onOpenChange, title, description, confirmLabel, cancelLabel = "Cancel", tone = "default", pending, onConfirm }: ConfirmDialogProps) {
  return (
    <Dialog open={open} onOpenChange={(o) => !pending && onOpenChange(o)}>
      <DialogContent
        title={title}
        description={description}
        hideClose
        onOpenAutoFocus={(e) => {
          e.preventDefault();
          (e.currentTarget as HTMLElement).querySelector<HTMLElement>("[data-cancel]")?.focus();
        }}
        footer={
          <>
            <DialogClose asChild>
              <Button variant="outline" disabled={pending} data-cancel>
                {cancelLabel}
              </Button>
            </DialogClose>
            <Button variant={tone === "destructive" ? "destructive" : "default"} loading={pending} onClick={onConfirm} data-testid="confirm-action">
              {confirmLabel}
            </Button>
          </>
        }
      >
        {null}
      </DialogContent>
    </Dialog>
  );
}
