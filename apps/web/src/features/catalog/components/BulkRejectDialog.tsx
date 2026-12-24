"use client";

import { useState } from "react";
import { Button, Callout, Dialog, DialogClose, DialogContent, Field, Input } from "@marunthagam/ui";
import type { BulkJob } from "../bulk";

const REASON_MAX = 200;

/**
 * Reject a waiting update, with an optional reason (0 to 200 characters) the creator can read. Enter sends, Esc closes.
 * The caller closes it once the request worked; a failure shows here, under the box.
 */
export function BulkRejectDialog({ job, pending, error, onClose, onReject }: { job: BulkJob | null; pending: boolean; error: string | null; onClose: () => void; onReject: (reason: string) => void }) {
  const [reason, setReason] = useState("");
  return (
    <Dialog open={job !== null} onOpenChange={(o) => !o && !pending && onClose()}>
      <DialogContent
        title={`Reject ${job?.number ?? "this update"}?`}
        description="Nothing will change. The person who started it can see your reason."
        data-testid="reject-dialog"
        footer={
          <>
            <DialogClose asChild>
              <Button variant="outline" disabled={pending}>
                Cancel
              </Button>
            </DialogClose>
            <Button type="submit" form="bulk-reject-form" variant="destructive" loading={pending} data-testid="reject-confirm">
              Reject update
            </Button>
          </>
        }
      >
        <form
          id="bulk-reject-form"
          className="flex flex-col gap-3"
          onSubmit={(e) => {
            e.preventDefault();
            onReject(reason);
          }}
        >
          <Field label="Reason" optional hint={`${reason.length}/${REASON_MAX}`}>
            <Input value={reason} maxLength={REASON_MAX} onChange={(e) => setReason(e.target.value)} autoFocus data-testid="reject-reason" />
          </Field>
          {error && <Callout tone="critical">{error}</Callout>}
        </form>
      </DialogContent>
    </Dialog>
  );
}
