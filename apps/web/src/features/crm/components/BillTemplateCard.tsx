"use client";

import { useState } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { Button, Callout, Card, Field, Input } from "@meno/ui";
import { templateName } from "@meno/validation";
import { api } from "@/lib/api";
import { problemMessage } from "@/lib/problem";
import { keys } from "@/lib/query/keys";

/** NTF-03: the approved template used by "Send on WhatsApp" on a bill. Placeholders: name, bill number, total. */
export function BillTemplateCard() {
  const qc = useQueryClient();
  const current = useQuery({ queryKey: keys.invoiceShare, queryFn: () => api.get("/api/v1/crm/invoice-shares/settings") });
  const [typed, setTyped] = useState<string | null>(null);
  const value = typed ?? current.data?.template ?? "";
  const valid = value === "" || templateName.safeParse(value).success;
  const save = useMutation({
    mutationFn: () => api.put("/api/v1/crm/invoice-shares/settings", { body: { template: value || undefined } }),
    onSuccess: (data) => qc.setQueryData(keys.invoiceShare, data),
  });
  return (
    <Card className="flex flex-col gap-3 p-4">
      {save.isError && <Callout tone="critical">{problemMessage(save.error, "Couldn't save the template.")}</Callout>}
      {save.isSuccess && <Callout tone="info">Saved.</Callout>}
      <div className="grid gap-3 sm:grid-cols-3">
        <Field label="Bill message template" error={valid ? undefined : "Use small letters, numbers and _."}>
          <Input maxLength={80} value={value} onChange={(e) => setTyped(e.target.value)} />
        </Field>
        <div className="self-end">
          <Button size="sm" loading={save.isPending} disabled={!valid} onClick={() => save.mutate()}>
            Save template
          </Button>
        </div>
      </div>
    </Card>
  );
}
