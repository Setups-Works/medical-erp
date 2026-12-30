"use client";

import { useState } from "react";
import { toast } from "sonner";
import type { WholesaleEInvoice } from "@marunthagam/api-client";
import { Button, Callout, Dialog, DialogContent, Field, Input, Select, formatInstantInZone } from "@marunthagam/ui";
import { einvoiceCancelForm, formErrors } from "@marunthagam/validation";
import { problemMessage } from "@/lib/problem";
import { useCancelEInvoice } from "../queries";

/** Cancel an e-invoice while the portal still takes it. The bill stays; a credit note takes the sale back. */
export function CancelEInvoice({ id, e, zone }: { id: string; e: WholesaleEInvoice; zone: string }) {
  const cancel = useCancelEInvoice();
  const [open, setOpen] = useState(false);
  const [v, setV] = useState({ reason: "", remark: "" });
  const [errors, setErrors] = useState<Record<string, string>>({});
  const [error, setError] = useState<string | null>(null);
  const submit = () => {
    const found = formErrors(einvoiceCancelForm.safeParse(v));
    setErrors(found);
    setError(null);
    if (Object.keys(found).length > 0) return;
    cancel.mutate({ id, ...v }, { onSuccess: () => { toast.success("E-invoice cancelled."); setOpen(false); }, onError: (err) => setError(problemMessage(err, "Couldn’t cancel the e-invoice.")) });
  };
  return (
    <div className="flex flex-wrap items-center gap-3">
      <Button size="sm" variant="ghost" onClick={() => setOpen(true)} data-testid="whi-einvoice-cancel">Cancel the e-invoice</Button>
      <span className="text-[12.5px] text-ink-3">Possible until {formatInstantInZone(e.cancelUntil, zone)}</span>
      <Dialog open={open} onOpenChange={setOpen}>
        <DialogContent title="Cancel the e-invoice" description="The bill itself stays. Make a credit note to take the sale back. This bill number can’t get another e-invoice.">
          <div className="flex flex-col gap-3" data-testid="whi-cancel-form">
            {error && <Callout tone="critical">{error}</Callout>}
            <Field label="Reason" error={errors.reason} required>
              <Select value={v.reason} onValueChange={(reason) => setV({ ...v, reason })} options={(e.cancelReasons ?? []).map((r) => ({ value: r.code ?? "", label: r.label ?? "" }))} placeholder="Choose" data-testid="whi-cancel-reason" />
            </Field>
            <Field label="Note for the portal" error={errors.remark} required>
              <Input maxLength={100} value={v.remark} onChange={(ev) => setV({ ...v, remark: ev.target.value })} data-testid="whi-cancel-remark" />
            </Field>
            <div className="flex justify-end gap-2">
              <Button variant="ghost" onClick={() => setOpen(false)}>Keep it</Button>
              <Button variant="destructive" onClick={submit} loading={cancel.isPending} data-testid="whi-cancel-confirm">Cancel the e-invoice</Button>
            </div>
          </div>
        </DialogContent>
      </Dialog>
    </div>
  );
}
