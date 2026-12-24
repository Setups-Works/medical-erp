"use client";

import { useState } from "react";
import type { ApiKey, ApiKeySecret } from "@marunthagam/api-client";
import { Badge, Button, Callout, DataTable, PageHeader, Sheet, formatCount, formatDate, type TableColumn } from "@marunthagam/ui";
import { formatDateTime } from "@/features/reports/utils";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { useApiKeys } from "../queries";
import { KEY_STATUS } from "../utils";
import { ApiKeyForm } from "./ApiKeyForm";
import { ApiKeySheet } from "./ApiKeySheet";
import { SecretNotice } from "./SecretNotice";

const COLUMNS: TableColumn<ApiKey>[] = [
  { key: "name", header: "Name", className: "py-2 min-w-[140px]", cell: (k) => <span className="flex flex-col"><span className="font-medium text-ink" translate="no">{k.name}</span><span className="text-[12px] text-ink-3">{`Made by ${k.ownerName}`}</span></span> },
  { key: "status", header: "Status", cell: (k) => <Badge tint={KEY_STATUS[k.status ?? ""]?.tint ?? "slate"}>{KEY_STATUS[k.status ?? ""]?.label ?? k.status}</Badge> },
  { key: "scopes", header: "May do", cell: (k) => (k.scopes?.length === 1 ? "1 thing" : `${k.scopes?.length} things`) },
  { key: "expires", header: "Expires", className: "whitespace-nowrap", cell: (k) => (k.expiresOn ? formatDate(k.expiresOn) : "Never") },
  { key: "used", header: "Last used", className: "whitespace-nowrap", cell: (k) => (k.lastUsedAt ? formatDateTime(k.lastUsedAt) : "Not used yet") },
  { key: "calls", header: "Calls, 30 days", numeric: true, cell: (k) => formatCount(k.calls ?? 0) },
];

/** /admin/api-keys (ADM-12, INT-05): keys that let other programs use this business's data. */
export function ApiKeysScreen() {
  const permissions = usePermissions();
  const allowed = permissions.has("developer.key.view");
  const keys = useApiKeys(allowed);
  const [adding, setAdding] = useState(false);
  const [openId, setOpenId] = useState<string | null>(null);
  const [secret, setSecret] = useState<ApiKeySecret | null>(null);
  const d = keys.data;
  const show = (made: ApiKeySecret) => {
    setAdding(false);
    setSecret(made);
  };
  return (
    <div className="flex flex-col gap-4">
      <PageHeader
        eyebrow="Administration"
        title="API keys"
        description="Let another program, such as your web shop, use your data. Each key opens only what you tick."
        className="mb-2"
        actions={d?.canManage && <Button onClick={() => setAdding(true)}>New key</Button>}
      />
      {!allowed && !permissions.isPending && <Callout tone="warning">You don&rsquo;t have permission to see API keys. Ask the business owner if you need it.</Callout>}
      {secret && (
        <SecretNotice
          title="Copy the secret now: it is not shown again"
          rows={[{ label: "Key ID", value: secret.key?.clientId ?? "" }, { label: "Secret", value: secret.secret ?? "", testId: "api-key-secret" }]}
          note="Whoever has both can use the key. Keep them in the program’s settings, never in a web page or an email."
          onDone={() => setSecret(null)}
        />
      )}
      {keys.isError && <Callout tone="critical">{problemMessage(keys.error, "Couldn’t load the API keys.")}</Callout>}
      {allowed && !keys.isError && (
        <DataTable label="API keys" rows={d?.items ?? []} getKey={(k) => k.id ?? ""} columns={COLUMNS} loading={keys.isPending} onRowClick={(k) => setOpenId(k.id ?? null)} emptyTitle="No API keys yet." data-testid="api-keys" />
      )}
      {d && (
        <>
          <Sheet open={adding} onOpenChange={setAdding} title="New API key" description="It acts for you: the same branches, and never more than you may do.">
            <ApiKeyForm list={d} onMade={show} onCancel={() => setAdding(false)} />
          </Sheet>
          <ApiKeySheet key={openId ?? "none"} apiKey={d.items?.find((k) => k.id === openId) ?? null} list={d} onClose={() => setOpenId(null)} onSecret={show} />
        </>
      )}
    </div>
  );
}
