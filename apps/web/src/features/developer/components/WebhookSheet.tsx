"use client";

import { useState } from "react";
import type { Webhook, WebhookList, WebhookSecret } from "@marunthagam/api-client";
import { Badge, Button, Callout, ConfirmDialog, Sheet, formatDate } from "@marunthagam/ui";
import { toast } from "sonner";
import { problemMessage } from "@/lib/problem";
import { useDeleteWebhook, useRenewWebhook, useTestWebhook } from "../queries";
import { messageExample } from "../utils";
import { WebhookForm } from "./WebhookForm";
import { WebhookMessages } from "./WebhookMessages";

/** One webhook: what it sends, what became of it, a test, and change, new secret or remove. */
export function WebhookSheet({ webhook, list, onClose, onSecret }: { webhook: Webhook | null; list: WebhookList; onClose: () => void; onSecret: (made: WebhookSecret) => void }) {
  const [editing, setEditing] = useState(false);
  const [asking, setAsking] = useState<"renew" | "remove" | null>(null);
  const renew = useRenewWebhook();
  const remove = useDeleteWebhook();
  const test = useTestWebhook();
  const events = (list.events ?? []).filter((e) => webhook?.events?.includes(e.code ?? ""));

  async function confirmed() {
    const id = webhook?.id ?? "";
    try {
      if (asking === "renew") onSecret(await renew.mutateAsync(id));
      else {
        await remove.mutateAsync(id);
        toast.success("Webhook removed.");
      }
      onClose();
    } catch (e) {
      toast.error(problemMessage(e, "Couldn’t do that."));
    }
    setAsking(null);
  }

  return (
    <Sheet open={webhook !== null} onOpenChange={(o) => !o && onClose()} title={webhook?.name ?? "Webhook"} description={webhook ? `Added on ${formatDate(webhook.createdAt ?? "")}` : undefined}>
      {webhook && editing && <WebhookForm list={list} webhook={webhook} onSaved={onClose} onCancel={() => setEditing(false)} />}
      {webhook && !editing && (
        <div className="flex flex-col gap-5 text-[13.5px] text-ink-2" data-testid="webhook-details">
          {webhook.stoppedReason && <Callout tone="critical" title="Marunthagam stopped this webhook">{`${webhook.stoppedReason} Check the program, then choose Change and switch it on.`}</Callout>}
          <dl className="grid grid-cols-[auto_1fr] gap-x-6 gap-y-2">
            <dt className="text-ink-3">Status</dt><dd><Badge tint={webhook.enabled ? "green" : "slate"}>{webhook.enabled ? "On" : "Off"}</Badge></dd>
            <dt className="text-ink-3">Address</dt><dd className="break-all font-mono text-[12.5px]" translate="no">{webhook.url}</dd>
            <dt className="text-ink-3">Secret</dt><dd className="font-mono text-[12.5px]" translate="no">{`…${webhook.secretHint}`}</dd>
          </dl>
          <section className="flex flex-col gap-2">
            <h3 className="text-[14px] font-medium text-ink">Send a message when</h3>
            <ul className="flex flex-col gap-1">{events.map((e) => <li key={e.code}>{e.label}</li>)}</ul>
          </section>
          {list.canManage && (
            <div className="flex flex-wrap gap-2 border-y border-line py-4">
              <Button variant="outline" disabled={!webhook.enabled} loading={test.isPending} onClick={() => test.mutate(webhook.id ?? "", { onSuccess: () => toast.success("The test is on its way."), onError: (e) => toast.error(problemMessage(e, "Couldn’t send the test.")) })}>Send a test</Button>
              <Button variant="outline" onClick={() => setEditing(true)}>Change</Button>
              <Button variant="outline" onClick={() => setAsking("renew")}>Make a new secret</Button>
              <Button variant="destructive" onClick={() => setAsking("remove")}>Remove</Button>
            </div>
          )}
          <WebhookMessages id={webhook.id ?? ""} list={list} canSend={Boolean(list.canManage && webhook.enabled)} />
          <section className="flex flex-col gap-2">
            <h3 className="text-[14px] font-medium text-ink">For the program’s builder</h3>
            <p className="text-[13px] text-ink-3">A message names the record; read it with an API key. The signature is the HMAC-SHA256 of the time, a dot and the body, made with the secret. The same message can arrive twice: use its id to skip repeats.</p>
            <pre className="overflow-x-auto rounded-tile bg-sunken p-3 font-mono text-[12px] text-ink" tabIndex={0} aria-label="Example message" translate="no">{messageExample(events[0]?.code ?? "", events[0]?.path ?? "")}</pre>
          </section>
        </div>
      )}
      <ConfirmDialog
        open={asking !== null}
        onOpenChange={(o) => !o && setAsking(null)}
        title={asking === "renew" ? "Make a new secret?" : "Remove this webhook?"}
        description={asking === "renew" ? "The old secret stops at once. Put the new one in the program straight away, or it will refuse the messages." : "No more messages are sent, and the list of sent messages is deleted."}
        confirmLabel={asking === "renew" ? "Make a new secret" : "Remove"}
        tone={asking === "remove" ? "destructive" : "default"}
        pending={renew.isPending || remove.isPending}
        onConfirm={() => void confirmed()}
      />
    </Sheet>
  );
}
