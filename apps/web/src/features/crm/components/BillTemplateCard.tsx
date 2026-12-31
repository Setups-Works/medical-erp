"use client";

import { useState } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { Button, Callout, Card } from "@marunthagam/ui";
import { api } from "@/lib/api";
import { problemMessage } from "@/lib/problem";
import { keys } from "@/lib/query/keys";
import { TemplatePicker } from "./TemplatePicker";

const READY_MADE = "bill_ready";

/** NTF-03: the wording used by "Send on WhatsApp" on a bill. The ready-made one is used until another is chosen. */
export function BillTemplateCard() {
  const qc = useQueryClient();
  const current = useQuery({ queryKey: keys.invoiceShare, queryFn: () => api.get("/api/v1/crm/invoice-shares/settings") });
  const [picked, setPicked] = useState<string | null>(null);
  const value = picked ?? current.data?.template ?? READY_MADE;
  const save = useMutation({
    mutationFn: () => api.put("/api/v1/crm/invoice-shares/settings", { body: { template: value } }),
    onSuccess: (data) => {
      qc.setQueryData(keys.invoiceShare, data);
      void qc.invalidateQueries({ queryKey: keys.whatsappUsage.all });
    },
  });
  return (
    <Card className="flex max-w-xl flex-col gap-3 p-4">
      <h2 className="text-[14px] font-medium text-ink">Bill message</h2>
      <p className="text-[12.5px] text-ink-3">Sent when you press Send on WhatsApp on a bill. The blanks are filled with the customer’s name, bill number and total.</p>
      {save.isError && <Callout tone="critical">{problemMessage(save.error, "Couldn't save the message.")}</Callout>}
      {save.isSuccess && <Callout tone="info">Saved.</Callout>}
      <TemplatePicker label="Message" readyMade={READY_MADE} value={value} onChange={setPicked} data-testid="bill-template" />
      <div>
        <Button size="sm" loading={save.isPending} onClick={() => save.mutate()}>
          Save
        </Button>
      </div>
    </Card>
  );
}
