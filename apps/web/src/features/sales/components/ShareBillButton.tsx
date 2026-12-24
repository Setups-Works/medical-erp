"use client";

import { useMutation } from "@tanstack/react-query";
import { Button } from "@marunthagam/ui";
import { api } from "@/lib/api";
import { problemMessage } from "@/lib/problem";

/** NTF-03 / POS-11: sends the bill's number and total to its customer. The API checks the customer and the connection. */
export function ShareBillButton({ invoiceId, channel = "whatsapp" }: { invoiceId: string; channel?: "whatsapp" | "sms" }) {
  const share = useMutation({ mutationFn: () => api.post(channel === "sms" ? "/api/v1/crm/invoice-shares/sms" : "/api/v1/crm/invoice-shares", { body: { invoiceId } }) });
  return (
    <div className="flex flex-wrap items-center gap-2">
      <Button variant="ghost" loading={share.isPending} onClick={() => share.mutate()} data-testid={channel === "sms" ? "share-bill-sms" : "share-bill"}>
        {channel === "sms" ? "Send by SMS" : "Send on WhatsApp"}
      </Button>
      <span className="text-[12.5px] text-ink-3" role="status">
        {share.isError ? problemMessage(share.error, "Couldn't send the bill.") : share.data ? (share.data.sent ? "Sent." : share.data.reason) : ""}
      </span>
    </div>
  );
}
