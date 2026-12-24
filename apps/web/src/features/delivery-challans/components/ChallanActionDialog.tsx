"use client";

import { zodResolver } from "@hookform/resolvers/zod";
import { useEffect, useMemo, useState } from "react";
import { Controller, useForm } from "react-hook-form";
import { isApiError } from "@marunthagam/api-client";
import { Button, Callout, DatePicker, Dialog, DialogContent, Field, Input, Select, Textarea } from "@marunthagam/ui";
import { CHALLAN_DEFAULT_REASON_MAX, cancelChallanFormFor, deliverChallanForm, dispatchChallanFormFor, lrChallanFormFor } from "@marunthagam/validation";
import { usePartyTransport } from "@/features/party/groupQueries";
import { useDocumentMasters } from "@/features/sales/queries";
import { usePermissions } from "@/hooks/usePermissions";
import { useCancelChallan, useDeliverChallan, useDispatchChallan, useUpdateChallanLr } from "../queries";
import { challanErrorMessage, isStale, type ChallanRef } from "../utils";

export type ChallanAction = { kind: "dispatch" | "lr" | "deliver" | "cancel"; challan: ChallanRef };

const NONE = "__none";
const FIELD: Record<string, string> = { SALES_CHALLAN_VEHICLE_INVALID: "vehicleNo", SALES_CHALLAN_LR_INVALID: "lrNo", SALES_CHALLAN_LR_DATE_INVALID: "lrDate", SALES_CHALLAN_TRANSPORTER_INVALID: "transporterId", SALES_CHALLAN_RECEIVED_BY_INVALID: "receivedBy", SALES_CHALLAN_REASON_INVALID: "reason" };
const COPY = {
  dispatch: { title: "Dispatch", description: "Hand the parcels over. The transporter, vehicle and L.R. are all optional: leave them empty for your own delivery, and add the L.R. later.", submit: "Dispatch" },
  lr: { title: "L.R. for", description: "The L.R. number often arrives after the lorry has left. You can correct it again until the challan is delivered.", submit: "Save L.R." },
  deliver: { title: "Mark delivered:", description: "Record that the customer has the parcels, and who received them.", submit: "Mark delivered" },
  cancel: { title: "Cancel", description: "Only a packed challan can be cancelled. Its quantities go back to the order so they can be packed again. This is kept in the audit trail.", submit: "Cancel challan" },
} as const;

/** Dispatch, L.R. update, delivery and cancel of a challan: one dialog, one small form per kind. Sends the version the person saw. */
export function ChallanActionDialog({ action, reasonMax, onClose, onDone }: { action: ChallanAction | null; reasonMax?: number; onClose: () => void; onDone: (message: string) => void }) {
  return (
    <Dialog open={action !== null} onOpenChange={(o) => !o && onClose()}>
      {action && <ActionForm key={`${action.kind}-${action.challan.id}`} action={action} reasonMax={reasonMax ?? CHALLAN_DEFAULT_REASON_MAX} onClose={onClose} onDone={onDone} />}
    </Dialog>
  );
}

type Values = { transporterId: string; vehicleNo: string; lrNo: string; lrDate: string; receivedBy: string; reason: string };

function ActionForm({ action, reasonMax, onClose, onDone }: { action: ChallanAction; reasonMax: number; onClose: () => void; onDone: (message: string) => void }) {
  const { kind, challan } = action;
  const permissions = usePermissions();
  const transporters = useDocumentMasters("transporters", { active: true }, 0);
  const canPickTransporter = kind === "dispatch" && permissions.has("sales.master.view") && !transporters.isError;
  const dispatch = useDispatchChallan();
  const lr = useUpdateChallanLr();
  const deliver = useDeliverChallan();
  const cancel = useCancelChallan();
  const schema = useMemo(() => {
    if (kind === "dispatch") return dispatchChallanFormFor(challan.docDate);
    if (kind === "lr") return lrChallanFormFor(challan.docDate);
    if (kind === "deliver") return deliverChallanForm;
    return cancelChallanFormFor(reasonMax);
  }, [kind, challan.docDate, reasonMax]);
  const form = useForm<Values>({
    // The four schemas each check their own fields; the form holds the union so one component serves all kinds.
    resolver: zodResolver(schema as never) as never,
    defaultValues: { transporterId: NONE, vehicleNo: "", lrNo: challan.lrNo ?? "", lrDate: challan.lrDate ?? "", receivedBy: "", reason: "" },
  });
  // PTY-26: the customer's default transporter is offered when dispatching (only if the business switched the setting on
  // and the transporter is still active). It is a suggestion: the person can change or clear it.
  const defaults = usePartyTransport(kind === "dispatch" ? (challan.customerId ?? "") : "");
  const suggested = defaults.data?.enabled && defaults.data.transporterActive ? defaults.data.transporterId : undefined;
  useEffect(() => {
    if (suggested && !form.formState.dirtyFields.transporterId) form.setValue("transporterId", suggested);
  }, [suggested, form]);
  const [formError, setFormError] = useState<string | null>(null);
  const [stale, setStale] = useState(false);
  const { errors, isSubmitting } = form.formState;
  const copy = COPY[kind];
  const reason = form.watch("reason");

  const onSubmit = form.handleSubmit(async (v) => {
    setFormError(null);
    const base = { id: challan.id, version: challan.version };
    try {
      if (kind === "dispatch") {
        await dispatch.mutateAsync({ ...base, body: { transporterId: v.transporterId && v.transporterId !== NONE ? v.transporterId : undefined, vehicleNo: v.vehicleNo.trim() || undefined, lrNo: v.lrNo.trim() || undefined, lrDate: v.lrDate || undefined } });
        onDone(`Challan ${challan.docNo} dispatched.`);
      } else if (kind === "lr") {
        await lr.mutateAsync({ ...base, body: { lrNo: v.lrNo.trim(), lrDate: v.lrDate || undefined } });
        onDone(`L.R. saved for ${challan.docNo}.`);
      } else if (kind === "deliver") {
        await deliver.mutateAsync({ ...base, body: { receivedBy: v.receivedBy.trim() } });
        onDone(`Challan ${challan.docNo} marked delivered.`);
      } else {
        await cancel.mutateAsync({ ...base, body: { reason: v.reason.trim() } });
        onDone(`Challan ${challan.docNo} cancelled.`);
      }
    } catch (e) {
      const field = isApiError(e) ? FIELD[e.code] : undefined;
      if (field) return form.setError(field as keyof Values, { type: "server", message: challanErrorMessage(e, "Check this field.") });
      setStale(isStale(e));
      setFormError(challanErrorMessage(e, "Couldn't save the change. Try again."));
    }
  });

  const transporterOptions = [{ value: NONE, label: "Own delivery (no transporter)" }, ...(transporters.data?.items ?? []).map((t) => ({ value: t.id ?? "", label: t.name ?? "" }))];

  return (
    <DialogContent
      title={`${copy.title} ${challan.docNo}${kind === "dispatch" || kind === "cancel" ? "?" : ""}`}
      description={copy.description}
      footer={
        stale ? (
          <Button type="button" onClick={onClose} data-testid="dc-action-reload">
            Close and reload the list
          </Button>
        ) : (
          <>
            <Button type="button" variant="outline" onClick={onClose} disabled={isSubmitting}>
              {kind === "cancel" ? "Keep the challan" : "Not now"}
            </Button>
            <Button type="submit" form="dc-action-form" variant={kind === "cancel" ? "destructive" : "default"} loading={isSubmitting} data-testid="dc-action-submit">
              {copy.submit}
            </Button>
          </>
        )
      }
    >
      <form id="dc-action-form" onSubmit={(e) => void onSubmit(e)} noValidate className="flex flex-col gap-3" data-testid={`dc-${kind}-form`}>
        {formError && <Callout tone="critical">{formError}</Callout>}
        {kind === "dispatch" && (
          <>
            {canPickTransporter && (
              <Field label="Transporter" error={errors.transporterId?.message} optional>
                <Controller control={form.control} name="transporterId" render={({ field }) => <Select value={field.value} onValueChange={field.onChange} options={transporterOptions} placeholder="Choose" />} />
              </Field>
            )}
            <Field label="Vehicle number" error={errors.vehicleNo?.message} optional>
              <Input autoComplete="off" {...form.register("vehicleNo")} data-testid="dc-vehicle" />
            </Field>
          </>
        )}
        {(kind === "dispatch" || kind === "lr") && (
          <div className="grid gap-3 sm:grid-cols-2">
            <Field label="L.R. number" error={errors.lrNo?.message} optional={kind === "dispatch"} required={kind === "lr"}>
              <Input autoComplete="off" autoFocus={kind === "lr"} {...form.register("lrNo")} data-testid="dc-lr-no" />
            </Field>
            <Field label="L.R. date" error={errors.lrDate?.message} optional>
              <Controller control={form.control} name="lrDate" render={({ field }) => <DatePicker value={field.value} onChange={field.onChange} min={challan.docDate} placeholder="Pick a date" />} />
            </Field>
          </div>
        )}
        {kind === "deliver" && (
          <Field label="Received by" error={errors.receivedBy?.message} required>
            <Input autoComplete="off" autoFocus {...form.register("receivedBy")} data-testid="dc-received-by" />
          </Field>
        )}
        {kind === "cancel" && (
          <Field label="Reason" error={errors.reason?.message} hint={`${reason.length} / ${reasonMax}`} required>
            <Textarea rows={3} autoFocus maxLength={reasonMax + 50} {...form.register("reason")} data-testid="dc-cancel-reason" />
          </Field>
        )}
      </form>
    </DialogContent>
  );
}
