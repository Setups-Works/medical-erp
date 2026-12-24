"use client";

import { useState } from "react";
import { Button, Callout, Dialog, DialogContent } from "@marunthagam/ui";
import { useDiscardHeldBill } from "../heldQueries";
import { billName, heldErrorMessage, isHeldStale } from "../heldUtils";

export type HeldBillRef = { id: string; label?: string; version: number };

/**
 * "Discard this bill?" for a held bill. Sends the version the person saw (If-Match). If someone else changed or discarded
 * the bill first, the API says so and the dialog offers to close: the list has already been reloaded.
 */
export function DiscardHeldBillDialog({ bill, onClose, onDone }: { bill: HeldBillRef | null; onClose: () => void; onDone: (message: string) => void }) {
  return (
    <Dialog open={bill !== null} onOpenChange={(o) => !o && onClose()}>
      {bill && <DiscardForm key={bill.id} bill={bill} onClose={onClose} onDone={onDone} />}
    </Dialog>
  );
}

function DiscardForm({ bill, onClose, onDone }: { bill: HeldBillRef; onClose: () => void; onDone: (message: string) => void }) {
  const discard = useDiscardHeldBill();
  const [error, setError] = useState<string | null>(null);
  const [stale, setStale] = useState(false);
  const name = billName(bill.label);

  const discardNow = async () => {
    setError(null);
    try {
      await discard.mutateAsync({ id: bill.id, version: bill.version });
      onDone(`${name} discarded.`);
    } catch (e) {
      setStale(isHeldStale(e));
      setError(heldErrorMessage(e, "Couldn't discard the bill. Try again."));
    }
  };

  return (
    <DialogContent
      title={`Discard ${name}?`}
      description="This cannot be undone. The bill is kept in the list as Discarded."
      footer={
        stale ? (
          <Button type="button" onClick={onClose} data-testid="hld-dialog-reload">
            Close and reload the list
          </Button>
        ) : (
          <>
            <Button type="button" variant="outline" onClick={onClose} disabled={discard.isPending}>
              Keep the bill
            </Button>
            <Button type="button" variant="destructive" loading={discard.isPending} onClick={() => void discardNow()} data-testid="hld-discard-confirm">
              Discard bill
            </Button>
          </>
        )
      }
    >
      {error && (
        <Callout tone="critical">
          <span data-testid="hld-dialog-error">{error}</span>
        </Callout>
      )}
    </DialogContent>
  );
}
