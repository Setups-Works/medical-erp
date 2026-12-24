"use client";

import { useState } from "react";
import type { ApiKey, ApiKeyList, ApiKeySecret } from "@marunthagam/api-client";
import { Badge, Button, Callout, ConfirmDialog, Sheet, formatCount, formatDate } from "@marunthagam/ui";
import { toast } from "sonner";
import { formatDateTime } from "@/features/reports/utils";
import { problemMessage } from "@/lib/problem";
import { env } from "@/config/env";
import { useRenewApiKey, useRevokeApiKey } from "../queries";
import { KEY_STATUS, tokenExample } from "../utils";
import { ApiKeyForm } from "./ApiKeyForm";

/** One key: what it may do, its use, how to call the API with it, and change, renew or revoke it. */
export function ApiKeySheet({ apiKey, list, onClose, onSecret }: { apiKey: ApiKey | null; list: ApiKeyList; onClose: () => void; onSecret: (made: ApiKeySecret) => void }) {
  const [editing, setEditing] = useState(false);
  const [asking, setAsking] = useState<"renew" | "revoke" | null>(null);
  const renew = useRenewApiKey();
  const revoke = useRevokeApiKey();
  const status = KEY_STATUS[apiKey?.status ?? ""];
  const scopes = (list.scopes ?? []).filter((s) => apiKey?.scopes?.includes(s.code ?? ""));
  const origin = env.apiBaseUrl || (typeof window === "undefined" ? "" : window.location.origin);
  const first = scopes[0]?.endpoints?.find((e) => e.method === "GET" && !e.path?.includes("*"))?.path ?? "/api/v1/items";

  async function confirmed() {
    const id = apiKey?.id ?? "";
    try {
      if (asking === "renew") onSecret(await renew.mutateAsync(id));
      else {
        await revoke.mutateAsync(id);
        toast.success("API key revoked.");
      }
      onClose();
    } catch (e) {
      toast.error(problemMessage(e, "Couldn’t do that."));
    }
    setAsking(null);
  }

  return (
    <Sheet open={apiKey !== null} onOpenChange={(o) => !o && onClose()} title={apiKey?.name ?? "API key"} description={apiKey ? `Made by ${apiKey.ownerName} on ${formatDate(apiKey.createdAt ?? "")}` : undefined}>
      {apiKey && editing && <ApiKeyForm list={list} apiKey={apiKey} onSaved={onClose} onCancel={() => setEditing(false)} />}
      {apiKey && !editing && (
        <div className="flex flex-col gap-5 text-[13.5px] text-ink-2" data-testid="api-key-details">
          <div className="flex flex-wrap items-center gap-2">
            <Badge tint={status?.tint ?? "slate"}>{status?.label ?? apiKey.status}</Badge>
            {status?.note && <span className="text-[13px] text-ink-3">{status.note}</span>}
          </div>
          <dl className="grid grid-cols-[auto_1fr] gap-x-6 gap-y-2">
            <dt className="text-ink-3">Key ID</dt><dd className="break-all font-mono text-[12.5px]" translate="no">{apiKey.clientId}</dd>
            <dt className="text-ink-3">Secret</dt><dd className="font-mono text-[12.5px]" translate="no">{`…${apiKey.secretHint}`}</dd>
            <dt className="text-ink-3">Expires</dt><dd>{apiKey.expiresOn ? formatDate(apiKey.expiresOn) : "Never"}</dd>
            <dt className="text-ink-3">Calls a minute</dt><dd>{apiKey.requestsPerMinute}</dd>
            <dt className="text-ink-3">Addresses</dt><dd className="break-all">{apiKey.allowedIps?.length ? apiKey.allowedIps.join(", ") : "Any"}</dd>
            <dt className="text-ink-3">Last used</dt><dd>{apiKey.lastUsedAt ? formatDateTime(apiKey.lastUsedAt) : "Not used yet"}</dd>
            <dt className="text-ink-3">{`Last ${list.usageDays} days`}</dt><dd>{`${formatCount(apiKey.calls ?? 0)} calls, ${formatCount(apiKey.refused ?? 0)} refused, ${formatCount(apiKey.failed ?? 0)} failed`}</dd>
          </dl>
          {apiKey.oldSecretUntil && <Callout tone="info">{`The old secret works until ${formatDateTime(apiKey.oldSecretUntil)}.`}</Callout>}
          <section className="flex flex-col gap-2">
            <h3 className="text-[14px] font-medium text-ink">What it may do</h3>
            <ul className="flex flex-col gap-1">{scopes.map((s) => <li key={s.code}>{s.label}</li>)}</ul>
          </section>
          {apiKey.status === "ACTIVE" && (
            <section className="flex flex-col gap-2">
              <h3 className="text-[14px] font-medium text-ink">How to use it</h3>
              <p className="text-[13px] text-ink-3">{`Ask for a token, then send it with each call. A token lasts ${Math.round((list.tokenSeconds ?? 0) / 60)} minutes.`}</p>
              <pre className="overflow-x-auto rounded-tile bg-sunken p-3 font-mono text-[12px] text-ink" tabIndex={0} aria-label="Example calls" translate="no">{tokenExample(origin, apiKey.clientId ?? "", first)}</pre>
            </section>
          )}
          {list.canManage && apiKey.status !== "REVOKED" && (
            <div className="flex flex-wrap gap-2 border-t border-line pt-4">
              <Button variant="outline" onClick={() => setEditing(true)}>Change</Button>
              <Button variant="outline" onClick={() => setAsking("renew")}>Make a new secret</Button>
              <Button variant="destructive" onClick={() => setAsking("revoke")}>Revoke</Button>
            </div>
          )}
        </div>
      )}
      <ConfirmDialog
        open={asking !== null}
        onOpenChange={(o) => !o && setAsking(null)}
        title={asking === "renew" ? "Make a new secret?" : "Revoke this key?"}
        description={asking === "renew" ? `The old secret keeps working for ${list.renewalOverlapHours} hours, so you can change the program calmly.` : "The program using it is cut off at once. This can’t be undone; you can make a new key."}
        confirmLabel={asking === "renew" ? "Make a new secret" : "Revoke"}
        tone={asking === "revoke" ? "destructive" : "default"}
        pending={renew.isPending || revoke.isPending}
        onConfirm={() => void confirmed()}
      />
    </Sheet>
  );
}
