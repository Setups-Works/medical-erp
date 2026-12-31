"use client";

import { useRef } from "react";
import { Button, Dialog, DialogContent } from "@marunthagam/ui";

type Props = {
  open: boolean;
  /** The bill is already being typed: the dialog changes it instead of starting it. */
  started: boolean;
  title: string;
  /** The dialog's name when it is opened again to change something. */
  changeTitle: string;
  description: string;
  startLabel: string;
  onStart: () => void;
  onClose: () => void;
  children: React.ReactNode;
  "data-testid"?: string;
  startTestId?: string;
};

/** The first step of a bill or order: who it is for and the few facts it needs, in a dialog over the billing screen. */
export function BillingSetupDialog({ open, started, title, changeTitle, description, startLabel, onStart, onClose, children, "data-testid": testId, startTestId }: Props) {
  const start = useRef<HTMLButtonElement | null>(null);
  return (
    <Dialog open={open} onOpenChange={(o) => !o && onClose()}>
      <DialogContent
        title={started ? changeTitle : title}
        description={started ? undefined : description}
        className="sm:max-w-[760px]"
        data-testid={testId}
        onOpenAutoFocus={(e) => {
          e.preventDefault();
          ((e.currentTarget as HTMLElement).querySelector<HTMLElement>("input[type=search]") ?? start.current)?.focus();
        }}
        // The billing screen decides where the cursor goes next.
        onCloseAutoFocus={(e) => e.preventDefault()}
        footer={
          <>
            <Button type="button" variant="outline" onClick={onClose}>{started ? "Close" : "Cancel"}</Button>
            <Button ref={start} type="button" onClick={onStart} data-billing-start data-testid={startTestId}>{started ? "Done" : startLabel}</Button>
          </>
        }
      >
        {children}
      </DialogContent>
    </Dialog>
  );
}
