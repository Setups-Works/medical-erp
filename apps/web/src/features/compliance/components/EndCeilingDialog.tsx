"use client";

import { useState } from "react";
import type { CeilingEntry } from "@marunthagam/api-client";
import { Button, Callout, DatePicker, Dialog, DialogContent, Field, formatDate } from "@marunthagam/ui";
import { problemMessage } from "@/lib/problem";
import { useEndCeilingPrice } from "../queries";

/**
 * "End this entry": the last day the ceiling price applies. The only change a saved entry allows; it can't be undone
 * and the entry is never deleted. The date can't be before the entry's start (the API checks again). Render only while
 * open so every opening starts fresh.
 */
export function EndCeilingDialog({ entry, onClose, onEnded }: { entry: CeilingEntry; onClose: () => void; onEnded: (ended: CeilingEntry) => void }) {
  const end = useEndCeilingPrice();
  const [validTo, setValidTo] = useState("");
  const [error, setError] = useState<string | null>(null);
  const [fieldError, setFieldError] = useState<string | undefined>();

  const endEntry = async () => {
    setError(null);
    setFieldError(undefined);
    if (!validTo) {
      setFieldError("Choose the last day this ceiling price applies.");
      return;
    }
    try {
      onEnded(await end.mutateAsync({ id: entry.id ?? "", version: entry.version ?? 0, validTo }));
    } catch (e) {
      setError(problemMessage(e, "Couldn't end this entry. Try again."));
    }
  };

  return (
    <Dialog open onOpenChange={(o) => !o && !end.isPending && onClose()}>
      <DialogContent
        title="End this entry?"
        description={`The ceiling price for ${entry.itemName} stops applying after the day you choose. The entry stays on record and can't be changed or deleted. To record a new price, add a new entry starting the next day.`}
        footer={
          <>
            <Button variant="outline" onClick={onClose} disabled={end.isPending}>
              Keep it
            </Button>
            <Button variant="destructive" onClick={() => void endEntry()} loading={end.isPending} data-testid="ceiling-end-confirm">
              End this entry
            </Button>
          </>
        }
        data-testid="ceiling-end-dialog"
      >
        {error && <Callout tone="critical">{error}</Callout>}
        <Field label="Last day it applies" error={fieldError} hint={`It started on ${formatDate(entry.validFrom)}.`} required>
          <DatePicker value={validTo} onChange={setValidTo} min={entry.validFrom} />
        </Field>
      </DialogContent>
    </Dialog>
  );
}
