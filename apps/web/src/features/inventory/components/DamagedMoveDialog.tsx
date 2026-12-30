"use client";

import { useState } from "react";
import { toast } from "sonner";
import { isApiError, type DamagedLine } from "@marunthagam/api-client";
import { Button, Callout, Dialog, DialogContent, Field, Input, Segmented, Textarea } from "@marunthagam/ui";
import { damagedMoveForm } from "@marunthagam/validation";
import { useIdempotencyKey } from "@/hooks/useIdempotencyKey";
import { problemMessage } from "@/lib/problem";
import { useMoveDamagedStock } from "../queries";
import { formatQty, plainQty } from "../utils";

type Action = "PUT_BACK" | "THROWN_AWAY";

/** Puts part of a damaged batch back on the shelf (it was fine after all) or records that it was thrown away. */
export function DamagedMoveDialog({ line, onClose }: { line: DamagedLine; onClose: () => void }) {
  const move = useMoveDamagedStock(line.batchId ?? "");
  const key = useIdempotencyKey();
  const [action, setAction] = useState<Action>("PUT_BACK");
  const [qty, setQty] = useState(plainQty(line.damagedQty));
  const [note, setNote] = useState("");
  const [errors, setErrors] = useState<{ qty?: string; note?: string }>({});
  const [error, setError] = useState<string>();

  const save = async () => {
    setError(undefined);
    const parsed = damagedMoveForm(line.damagedQty ?? "").safeParse({ qty, note });
    if (!parsed.success) return setErrors(Object.fromEntries(parsed.error.issues.reverse().map((i) => [i.path[0], i.message])));
    setErrors({});
    try {
      await move.mutateAsync({ body: { action, ...parsed.data }, idempotencyKey: key.get() });
      key.reset();
      toast.success(action === "PUT_BACK" ? "Back in stock you can sell." : "Recorded as thrown away.");
      onClose();
    } catch (e) {
      if (isApiError(e)) key.reset();
      setError(problemMessage(e, "Couldn't move this stock. Try again."));
    }
  };

  return (
    <Dialog open onOpenChange={(open) => !open && onClose()}>
      <DialogContent title="Move damaged stock" description={`${line.itemName}, batch ${line.batchNo}. ${formatQty(line.damagedQty)} in damaged stock.`}>
        <div className="flex flex-col gap-3" data-testid="damaged-move">
          <Segmented
            aria-label="What happened"
            value={action}
            onValueChange={(v) => setAction(v as Action)}
            options={[
              { value: "PUT_BACK", label: "Fine after all, sell it" },
              { value: "THROWN_AWAY", label: "Thrown away" },
            ]}
          />
          <Field label="Quantity" error={errors.qty} required>
            <Input inputMode="decimal" value={qty} onChange={(e) => setQty(e.target.value)} data-testid="damaged-move-qty" />
          </Field>
          <Field label="Reason" error={errors.note} required>
            <Textarea rows={2} maxLength={200} value={note} onChange={(e) => setNote(e.target.value)} data-testid="damaged-move-note" />
          </Field>
          {error && <Callout tone="critical">{error}</Callout>}
          <div className="flex justify-end gap-2">
            <Button variant="outline" onClick={onClose}>
              Cancel
            </Button>
            <Button onClick={() => void save()} disabled={move.isPending} data-testid="damaged-move-save">
              Save
            </Button>
          </div>
        </div>
      </DialogContent>
    </Dialog>
  );
}
