"use client";

import { useState } from "react";
import { useForm } from "react-hook-form";
import { zodResolver } from "@hookform/resolvers/zod";
import { useMutation, useQueryClient } from "@tanstack/react-query";
import type { WhatsAppLinkedDevice } from "@marunthagam/api-client";
import { Button, Callout, Card, Checkbox, ConfirmDialog, Field, Input } from "@marunthagam/ui";
import { whatsappLinkForm, type WhatsAppLinkValues } from "@marunthagam/validation";
import { InvoiceQr } from "@/features/sales/components/InvoiceQr";
import { api } from "@/lib/api";
import { applyApiError, problemMessage } from "@/lib/problem";
import { keys } from "@/lib/query/keys";

const STATE: Record<string, string> = {
  CONNECTED: "Connected.",
  PAIRING: "Waiting for the QR code to be scanned.",
  DISCONNECTED: "Not connected.",
  LOGGED_OUT: "Unlinked.",
};

/** The business's own phone as the sender: consent, daily limit, QR code, status and unlink. */
export function LinkedDeviceCard({ device }: { device: WhatsAppLinkedDevice }) {
  const qc = useQueryClient();
  const [error, setError] = useState<string | null>(null);
  const [unlinking, setUnlinking] = useState(false);
  const save = (data: WhatsAppLinkedDevice) => {
    qc.setQueryData(keys.whatsappLinkedDevice, data);
    return qc.invalidateQueries({ queryKey: keys.campaigns });
  };
  const link = useMutation({
    mutationFn: (v: WhatsAppLinkValues) => api.post("/api/v1/whatsapp-linked-device", { body: { acceptRisk: v.acceptRisk, dailyLimit: Number(v.dailyLimit) } }),
    onSuccess: save,
  });
  const unlink = useMutation({
    mutationFn: () => api.delete("/api/v1/whatsapp-linked-device"),
    onSuccess: (data: WhatsAppLinkedDevice) => {
      setUnlinking(false);
      return save(data);
    },
  });
  const form = useForm<WhatsAppLinkValues>({ resolver: zodResolver(whatsappLinkForm), defaultValues: { acceptRisk: device.linked ?? false, dailyLimit: String(device.dailyLimit ?? "") } });
  const errors = form.formState.errors;
  const submit = form.handleSubmit(async (v) => {
    setError(null);
    try {
      await link.mutateAsync(v);
    } catch (e) {
      setError(applyApiError(e, form.setError));
    }
  });
  const connected = device.status === "CONNECTED";
  return (
    <Card className="flex flex-col gap-3 p-4" data-testid="linked-device">
      <h2 className="text-[14px] font-medium text-ink">Linked phone</h2>
      <p className="text-[12.5px] text-ink-3" data-testid="linked-device-state">
        {STATE[device.status ?? "DISCONNECTED"]}
        {device.phoneLast4 ? ` Number ending ${device.phoneLast4}.` : ""} Sent today {device.sentToday ?? 0} of {device.dailyLimit}.
      </p>
      {device.lastError && <Callout tone="critical">{device.lastError}</Callout>}
      {unlink.isError && <Callout tone="critical">{problemMessage(unlink.error, "Couldn't unlink the phone.")}</Callout>}
      <Callout tone="warning">
        This is not an official WhatsApp service. WhatsApp can ban a number that sends this way, especially for bulk messages. Use a number you can afford to lose, and
        write the message text for each template under Templates, usage and cost.
      </Callout>
      {device.qr && (
        <div className="flex flex-col gap-2">
          <p className="text-[13.5px] text-ink">On your phone open WhatsApp, then Linked devices, then Link a device, and scan this code.</p>
          <InvoiceQr value={device.qr} size={240} label="WhatsApp linking QR code" />
        </div>
      )}
      <form noValidate onSubmit={submit} className="grid gap-3 sm:grid-cols-2">
        {error && <Callout tone="critical">{error}</Callout>}
        <Field label="Most messages a day" error={errors.dailyLimit?.message} hint={`At most ${device.maxDailyLimit}.`}>
          <Input inputMode="numeric" maxLength={4} {...form.register("dailyLimit")} />
        </Field>
        <div className="flex flex-col gap-1 self-center">
          <label className="flex items-center gap-2 text-[13.5px] text-ink">
            <Checkbox {...form.register("acceptRisk")} />
            I understand the number may be banned
          </label>
          {errors.acceptRisk && <p className="text-[12.5px] text-ink-2" role="alert">{errors.acceptRisk.message}</p>}
        </div>
        <div className="flex gap-2">
          <Button type="submit" size="sm" loading={link.isPending}>
            {connected ? "Save limit" : "Show QR code"}
          </Button>
          {device.linked && (
            <Button type="button" size="sm" variant="ghost" onClick={() => setUnlinking(true)}>
              Unlink phone
            </Button>
          )}
        </div>
      </form>
      <ConfirmDialog
        open={unlinking}
        onOpenChange={setUnlinking}
        title="Unlink this phone?"
        description="Marunthagam stops sending WhatsApp until a phone is linked again."
        confirmLabel="Unlink"
        tone="destructive"
        pending={unlink.isPending}
        onConfirm={() => unlink.mutate(undefined, { onError: () => setUnlinking(false) })}
      />
    </Card>
  );
}
