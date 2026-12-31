"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import type { WhatsAppLinkedDevice } from "@marunthagam/api-client";
import { Callout, Card, ChoiceCards } from "@marunthagam/ui";
import { usePermissions } from "@/hooks/usePermissions";
import { api } from "@/lib/api";
import { problemMessage } from "@/lib/problem";
import { keys } from "@/lib/query/keys";
import { LinkedDeviceCard } from "./LinkedDeviceCard";
import { WhatsAppConnectionCard } from "./WhatsAppConnectionCard";

/** How this business sends WhatsApp (ADR-0032): Meta's Cloud API, or its own phone linked as a device. */
export function WhatsAppProviderSection() {
  const allowed = usePermissions().has("notification.whatsapp.manage");
  const qc = useQueryClient();
  const device = useQuery({
    queryKey: keys.whatsappLinkedDevice,
    queryFn: () => api.get("/api/v1/whatsapp-linked-device"),
    enabled: allowed,
    // The QR code changes every few seconds and the scan happens on the phone, so ask while waiting.
    refetchInterval: (q) => (q.state.data?.linked && q.state.data.status !== "CONNECTED" ? 3000 : false),
  });
  const choose = useMutation({
    mutationFn: (provider: "CLOUD_API" | "LINKED_DEVICE") => api.put("/api/v1/whatsapp-provider", { body: { provider } }),
    onSuccess: (data: WhatsAppLinkedDevice) => {
      qc.setQueryData(keys.whatsappLinkedDevice, data);
      return qc.invalidateQueries({ queryKey: keys.campaigns });
    },
  });
  if (!allowed) return null;
  const d = device.data;
  // The official connection must stay usable even when the choice can't be read (an older API, say).
  if (device.isError)
    return (
      <>
        <Callout tone="critical">{problemMessage(device.error, "Couldn't load the choice of how to send.")}</Callout>
        <WhatsAppConnectionCard />
      </>
    );
  if (!d) return null;
  return (
    <>
      <Card className="flex flex-col gap-3 p-4">
        <h2 className="text-[14px] font-medium text-ink">How to send</h2>
        {choose.isError && <Callout tone="critical">{problemMessage(choose.error, "Couldn't save the choice.")}</Callout>}
        <ChoiceCards
          aria-label="How to send WhatsApp messages"
          value={d.provider}
          onValueChange={(v) => v !== d.provider && choose.mutate(v === "LINKED_DEVICE" ? "LINKED_DEVICE" : "CLOUD_API")}
          options={[
            { value: "CLOUD_API", label: "WhatsApp Business (official)", description: "Meta’s Cloud API with your approved templates. Meta charges per message." },
            {
              value: "LINKED_DEVICE",
              label: "Linked phone (unofficial)",
              description: d.available ? "Scan a QR code with your WhatsApp. No Meta charge, but WhatsApp may ban the number." : "Not switched on for this server.",
              disabled: !d.available,
            },
          ]}
        />
      </Card>
      {d.provider === "LINKED_DEVICE" ? <LinkedDeviceCard device={d} /> : <WhatsAppConnectionCard />}
    </>
  );
}
